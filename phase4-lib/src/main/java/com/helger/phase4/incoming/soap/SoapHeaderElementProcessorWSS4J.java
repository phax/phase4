/*
 * Copyright (C) 2015-2026 Philip Helger (www.helger.com)
 * philip[at]helger[dot]com
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *         http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package com.helger.phase4.incoming.soap;

import java.io.File;
import java.io.IOException;
import java.security.Provider;
import java.security.cert.X509Certificate;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.Supplier;
import java.util.regex.Pattern;

import javax.xml.namespace.QName;

import org.apache.wss4j.common.crypto.AlgorithmSuite;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.apache.wss4j.common.util.AttachmentUtils;
import org.apache.wss4j.dom.WSConstants;
import org.apache.wss4j.dom.WSDataRef;
import org.apache.wss4j.dom.engine.WSSConfig;
import org.apache.wss4j.dom.engine.WSSecurityEngine;
import org.apache.wss4j.dom.engine.WSSecurityEngineResult;
import org.apache.wss4j.dom.handler.RequestData;
import org.apache.wss4j.dom.handler.WSHandlerResult;
import org.apache.wss4j.dom.str.STRParser;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Element;

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.io.stream.HasInputStream;
import com.helger.base.io.stream.StreamHelper;
import com.helger.base.log.LogEscapeHelper;
import com.helger.base.state.ESuccess;
import com.helger.base.string.StringHelper;
import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.CommonsHashSet;
import com.helger.collection.commons.ICommonsList;
import com.helger.collection.commons.ICommonsSet;
import com.helger.io.file.FileHelper;
import com.helger.phase4.CAS4;
import com.helger.phase4.attachment.WSS4JAttachment;
import com.helger.phase4.attachment.WSS4JAttachmentCallbackHandler;
import com.helger.phase4.config.AS4Configuration;
import com.helger.phase4.crypto.AS4SigningParams;
import com.helger.phase4.crypto.ECryptoAlgorithmSign;
import com.helger.phase4.crypto.ECryptoAlgorithmSignDigest;
import com.helger.phase4.crypto.ECryptoMode;
import com.helger.phase4.crypto.IAS4CryptoFactory;
import com.helger.phase4.crypto.IAS4DecryptParameterModifier;
import com.helger.phase4.ebms3header.Ebms3UserMessage;
import com.helger.phase4.error.AS4ErrorList;
import com.helger.phase4.incoming.AS4IncomingMessageState;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.model.error.EEbmsError;
import com.helger.phase4.model.message.MessageHelperMethods;
import com.helger.phase4.model.pmode.IPMode;
import com.helger.phase4.model.pmode.leg.PModeLeg;
import com.helger.phase4.util.MarkableFileInputStream;
import com.helger.phase4.wss.WSSConfigManager;
import com.helger.phase4.wss.WSSSynchronizer;
import com.helger.xml.XMLHelper;

/**
 * This class manages the WSS4J SOAP header
 *
 * @author Philip Helger
 * @author bayerlma
 */
@NotThreadSafe
public class SoapHeaderElementProcessorWSS4J implements ISoapHeaderElementProcessor
{
  /** The QName for which this processor should be invoked */
  public static final QName QNAME_SECURITY = new QName ("http://docs.oasis-open.org/wss/2004/01/oasis-200401-wss-wssecurity-secext-1.0.xsd",
                                                        "Security");
  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (SoapHeaderElementProcessorWSS4J.class);

  private final IAS4CryptoFactory m_aCryptoFactorySign;
  private final IAS4CryptoFactory m_aCryptoFactoryCrypt;
  private final Provider m_aSecurityProviderSignVerify;
  private final Supplier <? extends IPMode> m_aFallbackPModeProvider;
  private final IAS4DecryptParameterModifier m_aDecryptParameterModifier;
  private final AS4SigningParams m_aSigningParams;

  public SoapHeaderElementProcessorWSS4J (@NonNull final IAS4CryptoFactory aCryptoFactorySign,
                                          @NonNull final IAS4CryptoFactory aCryptoFactoryCrypt,
                                          @Nullable final Provider aSecurityProviderSignVerify,
                                          @NonNull final Supplier <? extends IPMode> aFallbackPModeProvider,
                                          @Nullable final IAS4DecryptParameterModifier aDecryptParameterModifier,
                                          @Nullable final AS4SigningParams aSigningParams)
  {
    ValueEnforcer.notNull (aCryptoFactorySign, "CryptoFactorySign");
    ValueEnforcer.notNull (aCryptoFactoryCrypt, "CryptoFactoryCrypt");
    ValueEnforcer.notNull (aFallbackPModeProvider, "FallbackPModeProvider");
    m_aCryptoFactorySign = aCryptoFactorySign;
    m_aCryptoFactoryCrypt = aCryptoFactoryCrypt;
    m_aSecurityProviderSignVerify = aSecurityProviderSignVerify;
    m_aFallbackPModeProvider = aFallbackPModeProvider;
    m_aDecryptParameterModifier = aDecryptParameterModifier;
    m_aSigningParams = aSigningParams;
  }

  @NonNull
  private ESuccess _verifyAndDecrypt (@NonNull final Document aSOAPDoc,
                                      @NonNull final ICommonsList <WSS4JAttachment> aAttachments,
                                      @NonNull final AS4IncomingMessageState aIncomingState,
                                      @NonNull final AS4ErrorList aProcessingErrorMessagesTarget,
                                      @NonNull final Supplier <? extends WSSConfig> aWSSConfigSupplier)
  {
    // Default is Leg 1, gets overwritten when a reference to a message id
    // exists and then uses leg2
    final Locale aLocale = aIncomingState.getLocale ();

    // Signing verification and Decryption
    try
    {
      // Convert to WSS4J attachments
      final AS4KeyStoreCallbackHandler aKeyStoreCallback = new AS4KeyStoreCallbackHandler (m_aCryptoFactoryCrypt);
      final WSS4JAttachmentCallbackHandler aAttachmentCallbackHandler = new WSS4JAttachmentCallbackHandler (aAttachments,
                                                                                                            aIncomingState.getResourceHelper ());

      // Resolve the WSS config here to ensure the context matches (either from
      // an instance of globally)
      final WSSConfig aWSSConfig = aWSSConfigSupplier.get ();

      if (m_aDecryptParameterModifier != null)
      {
        // Make any custom modifications necessary
        if (LOGGER.isTraceEnabled ())
          LOGGER.trace ("Before modifyWSSConfig");
        m_aDecryptParameterModifier.modifyWSSConfig (aWSSConfig);
        if (LOGGER.isTraceEnabled ())
          LOGGER.trace ("After modifyWSSConfig");
      }

      LOGGER.info ("phase4 --- verify-decrypt:start");

      // Configure RequestData needed for the check / decrypt process!
      final RequestData aRequestData = new RequestData ();
      aRequestData.setCallbackHandler (aKeyStoreCallback);
      if (aAttachments.isNotEmpty ())
        aRequestData.setAttachmentCallbackHandler (aAttachmentCallbackHandler);
      aRequestData.setSigVerCrypto (m_aCryptoFactorySign.getCrypto (ECryptoMode.DECRYPT_VERIFY));
      aRequestData.setDecCrypto (m_aCryptoFactoryCrypt.getCrypto (ECryptoMode.DECRYPT_VERIFY));
      aRequestData.setWssConfig (aWSSConfig);
      aRequestData.setSignatureProvider (m_aSecurityProviderSignVerify);

      // Add a test that only the algorithm from the PMode is effectively
      // delivered
      final PModeLeg aPModeLeg = aIncomingState.getEffectivePModeLeg ();
      if (aPModeLeg != null && aPModeLeg.hasSecurity ())
      {
        final AlgorithmSuite aAlgorithmSuite = new AlgorithmSuite ();
        boolean bUseAlgorithmSuite = false;

        // Does the PMode leg define an encryption algorithm?
        if (aPModeLeg.getSecurity ().getX509EncryptionAlgorithm () != null)
        {
          final String sAlgorithmURI = aPModeLeg.getSecurity ().getX509EncryptionAlgorithm ().getAlgorithmURI ();
          if (LOGGER.isDebugEnabled ())
            LOGGER.debug ("Testing that the received message was encrypted with algorithm '" + sAlgorithmURI + "'");

          aAlgorithmSuite.addEncryptionMethod (sAlgorithmURI);
          bUseAlgorithmSuite = true;
        }

        // Does the PMode leg define an signing algorithm?
        if (aPModeLeg.getSecurity ().getX509SignatureAlgorithm () != null)
        {
          final String sAlgorithmURI = aPModeLeg.getSecurity ().getX509SignatureAlgorithm ().getAlgorithmURI ();
          if (LOGGER.isDebugEnabled ())
            LOGGER.debug ("Testing that the received message was signed with algorithm '" + sAlgorithmURI + "'");

          aAlgorithmSuite.addSignatureMethod (sAlgorithmURI);
          bUseAlgorithmSuite = true;
        }

        if (bUseAlgorithmSuite)
          aRequestData.setAlgorithmSuite (aAlgorithmSuite);
      }

      // Enable CRL checking
      // Only works if Merlin.setCRLCertStore is also called
      // Revocation must be checked explicitly on application level afterwards (incl. proxy support
      // etc.)
      if (false)
        aRequestData.setEnableRevocation (true);

      final Collection <Pattern> aSignatureSubjectCertConstraints = m_aSigningParams != null &&
                                                                    m_aSigningParams.hasSubjectCertConstraints () ? m_aSigningParams.getAllSubjectCertConstraints ()
                                                                                                                  : null;
      if (aSignatureSubjectCertConstraints != null)
      {
        if (LOGGER.isTraceEnabled ())
          LOGGER.trace ("Applying setSubjectCertConstraints");
        aRequestData.setSubjectCertConstraints (aSignatureSubjectCertConstraints);
      }

      if (m_aDecryptParameterModifier != null)
      {
        // Make any custom modifications necessary
        if (LOGGER.isTraceEnabled ())
          LOGGER.trace ("Before modifyRequestData");
        m_aDecryptParameterModifier.modifyRequestData (aRequestData);
        if (LOGGER.isTraceEnabled ())
          LOGGER.trace ("After modifyRequestData");
      }

      // Upon success, the SOAP document contains the decrypted content
      // afterwards!
      final WSSecurityEngine aSecurityEngine = new WSSecurityEngine ();
      aSecurityEngine.setWssConfig (aWSSConfig);

      // This starts the main verification - throws an exception or may return null
      final WSHandlerResult aVerifyDecryptResults = aSecurityEngine.processSecurityHeader (aSOAPDoc, aRequestData);
      final List <WSSecurityEngineResult> aResults;
      if (aVerifyDecryptResults != null)
      {
        aResults = aVerifyDecryptResults.getResults ();
        LOGGER.info ("phase4 --- verify-decrypt:end -- " + aResults.size () + " results");
      }
      else
      {
        LOGGER.info ("phase4 --- verify-decrypt:end -- found no security header");
        aResults = new CommonsArrayList <> ();
      }

      // The certificate used for signing
      X509Certificate aSigningCert = null;
      STRParser.REFERENCE_TYPE eSigningReferenceType = null;

      // The certificate used for decrypting
      X509Certificate aDecryptingCert = null;
      STRParser.REFERENCE_TYPE eDecryptingReferenceType = null;

      // All elements and attachments that are effectively covered by the
      // signature (see issue #318)
      final ICommonsList <Element> aSignedElements = new CommonsArrayList <> ();
      final ICommonsSet <String> aSignedAttachmentIDs = new CommonsHashSet <> ();

      int nWSS4JSecurityActions = 0;
      for (final WSSecurityEngineResult aResult : aResults)
      {
        if (LOGGER.isDebugEnabled ())
          LOGGER.debug ("WSSecurityEngineResult: " + LogEscapeHelper.getEscaped (aResult.toString ()));

        final Integer aAction = (Integer) aResult.get (WSSecurityEngineResult.TAG_ACTION);
        final int nAction = aAction != null ? aAction.intValue () : 0;
        nWSS4JSecurityActions |= nAction;

        // Remember what was signed, to be able to check the signature coverage
        // afterwards (see issue #318)
        if (nAction == WSConstants.SIGN &&
            aResult.get (WSSecurityEngineResult.TAG_DATA_REF_URIS) instanceof final List <?> aDataRefs)
        {
          for (final Object aItem : aDataRefs)
            if (aItem instanceof final WSDataRef aDataRef)
            {
              if (aDataRef.isAttachment ())
              {
                // The wsu:Id of an attachment reference is "cid:<attachment ID>"
                final String sAttachmentID = StringHelper.trimStart (aDataRef.getWsuId (),
                                                                     MessageHelperMethods.PREFIX_CID);
                if (StringHelper.isNotEmpty (sAttachmentID))
                  aSignedAttachmentIDs.add (sAttachmentID);
              }
              else
              {
                final Element aProtectedElement = aDataRef.getProtectedElement ();
                if (aProtectedElement != null)
                  aSignedElements.add (aProtectedElement);
              }
            }
        }

        // Check the used certificate
        final X509Certificate aCert = (X509Certificate) aResult.get (WSSecurityEngineResult.TAG_X509_CERTIFICATE);
        if (aCert != null)
        {
          if (nAction == WSConstants.SIGN)
          {
            if (aSigningCert == null)
            {
              aSigningCert = aCert;
              LOGGER.info ("Message was signed with X509 certificate of subject '" +
                           LogEscapeHelper.getEscaped (aCert.getSubjectX500Principal ().toString ()) +
                           "' issued by '" +
                           LogEscapeHelper.getEscaped (aCert.getIssuerX500Principal ().toString ()) +
                           "'");
            }
            else
              if (aSigningCert != aCert)
                LOGGER.warn ("Found a second signing certificate");
          }
          else
            if (nAction == WSConstants.ENCR)
            {
              if (aDecryptingCert == null)
              {
                aDecryptingCert = aCert;
                LOGGER.info ("Message was decrypted with X509 certificate of subject '" +
                             LogEscapeHelper.getEscaped (aCert.getSubjectX500Principal ().toString ()) +
                             "' issued by '" +
                             LogEscapeHelper.getEscaped (aCert.getIssuerX500Principal ().toString ()) +
                             "'");
              }
              else
                if (aDecryptingCert != aCert)
                  LOGGER.warn ("Found a second decryption certificate");
            }

          // Get the certificate reference type
          // Only makes sense, if a certificate was found
          final STRParser.REFERENCE_TYPE eReferenceType = (STRParser.REFERENCE_TYPE) aResult.get (WSSecurityEngineResult.TAG_X509_REFERENCE_TYPE);
          if (eReferenceType != null)
          {
            if (nAction == WSConstants.SIGN)
            {
              if (eSigningReferenceType == null)
              {
                eSigningReferenceType = eReferenceType;
                LOGGER.info ("Message was signed using reference type " + eReferenceType);
              }
              else
                if (eSigningReferenceType != eReferenceType)
                  LOGGER.warn ("Found a second signing reference type (" +
                               eReferenceType +
                               " <> " +
                               eSigningReferenceType +
                               ")");
            }
            else
              if (nAction == WSConstants.ENCR)
              {
                if (eDecryptingReferenceType == null)
                {
                  eDecryptingReferenceType = eReferenceType;
                  LOGGER.info ("Message was decrypted using reference type " + eDecryptingReferenceType);
                }
                else
                  if (eDecryptingReferenceType != eReferenceType)
                    LOGGER.warn ("Found a second decrypted reference type (" +
                                 eReferenceType +
                                 " <> " +
                                 eSigningReferenceType +
                                 ")");
              }
          }
        }
      }
      // this determines if a signature check or a decryption happened
      aIncomingState.setSoapWSS4JSecurityActions (nWSS4JSecurityActions);

      // Remember the signature coverage for the check in AS4IncomingHandler
      // (see issue #318)
      aIncomingState.setSignatureCoverage (aSignedElements, aSignedAttachmentIDs);
      if (LOGGER.isDebugEnabled ())
        LOGGER.debug ("The signature of the incoming message covers " +
                      aSignedElements.size () +
                      " element(s) and the attachment(s) " +
                      LogEscapeHelper.getEscaped (aSignedAttachmentIDs.toString ()));

      // Remember in State
      aIncomingState.setSigningCertificate (aSigningCert);
      aIncomingState.setSigningCertificateReferenceType (eSigningReferenceType);
      aIncomingState.setDecryptingCertificate (aDecryptingCert);
      aIncomingState.setDecryptingCertificateReferenceType (eDecryptingReferenceType);
      aIncomingState.setDecryptedSoapDocument (aSOAPDoc);

      LOGGER.info ("phase4 --- attachment.storetemp:start");

      // Decrypting the Attachments
      final ICommonsList <WSS4JAttachment> aResponseAttachments = aAttachmentCallbackHandler.getAllResponseAttachments ();
      for (final WSS4JAttachment aResponseAttachment : aResponseAttachments)
      {
        // Always copy to a temporary file, so that decrypted content can be
        // read more than once. By default the stream can only be read once
        // Not nice, but working :)
        final File aTempFile = aIncomingState.getResourceHelper ().createTempFile ();
        if (StreamHelper.copyByteStream ()
                        .from (aResponseAttachment.getSourceStream ())
                        .closeFrom (true)
                        .to (FileHelper.getBufferedOutputStream (aTempFile))
                        .closeTo (true)
                        .build ()
                        .isFailure ())
        {
          // This is also the path of a failed AEAD authentication tag check. The temporary file
          // is incomplete and must not be used.
          final String sDetails = "Failed to write attachment '" +
                                  aResponseAttachment.getId () +
                                  "' to temporary file '" +
                                  aTempFile.getAbsolutePath () +
                                  "'";
          LOGGER.error (LogEscapeHelper.getEscaped (sDetails));
          aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_FAILED_DECRYPTION.errorBuilder (aLocale)
                                                                               .errorDetail (sDetails)
                                                                               .build ());
          return ESuccess.FAILURE;
        }
        aResponseAttachment.setSourceStreamProvider (HasInputStream.multiple (() -> MarkableFileInputStream.create (aTempFile)));
      }

      // Remember in State
      aIncomingState.setDecryptedAttachments (aResponseAttachments);
      LOGGER.info ("phase4 --- attachment.storetemp:end");

      return ESuccess.SUCCESS;
    }
    catch (final RuntimeException | WSSecurityException ex)
    {
      /**
       * Error processing the WSSecurity Header
       *
       * <pre>
       * java.lang.IndexOutOfBoundsException: null
      at java.io.ByteArrayInputStream.read(ByteArrayInputStream.java:180) ~[?:1.8.0_242]
      at org.apache.wss4j.common.util.AttachmentUtils$1.initCipher(AttachmentUtils.java:501) ~[wss4j-ws-security-common-2.3.0.jar:2.3.0]
      at org.apache.wss4j.common.util.AttachmentUtils$1.read(AttachmentUtils.java:535) ~[wss4j-ws-security-common-2.3.0.jar:2.3.0]
      at com.helger.commons.io.stream.StreamHelper._copyInputStreamToOutputStream(StreamHelper.java:218) ~[ph-commons-9.4.7.jar:9.4.7]
      at com.helger.commons.io.stream.StreamHelper.copyInputStreamToOutputStream(StreamHelper.java:312) ~[ph-commons-9.4.7.jar:9.4.7]
      at com.helger.commons.io.stream.StreamHelper.copyInputStreamToOutputStreamAndCloseOS(StreamHelper.java:429) ~[ph-commons-9.4.7.jar:9.4.7]
      at com.helger.phase4.servlet.soap.SOAPHeaderElementProcessorWSS4J._verifyAndDecrypt(SOAPHeaderElementProcessorWSS4J.java:187) ~[classes/:?]
       * </pre>
       *
       * The IllegalArgumentException happens in the same constellation, if the attachment stream is
       * a ph-commons NonBlockingByteArrayInputStream instead of a JDK ByteArrayInputStream:
       *
       * <pre>
       * java.lang.IllegalArgumentException: The value of 'Offset' must be &gt;= 0! The current value is: -1
      at com.helger.base.enforce.ValueEnforcer.isGE0(ValueEnforcer.java:1677)
      at com.helger.base.io.nonblocking.NonBlockingByteArrayInputStream.read(NonBlockingByteArrayInputStream.java:201)
      at org.apache.wss4j.common.util.AttachmentUtils$1.initCipher(AttachmentUtils.java:500) ~[wss4j-ws-security-common-4.0.1.jar]
      at org.apache.wss4j.common.util.AttachmentUtils$1.read(AttachmentUtils.java:534) ~[wss4j-ws-security-common-4.0.1.jar]
      at com.helger.base.io.stream.StreamHelper$CopyByteStreamBuilder._copyInputStreamToOutputStream(StreamHelper.java:630)
      at com.helger.phase4.incoming.soap.SoapHeaderElementProcessorWSS4J._verifyAndDecrypt(SoapHeaderElementProcessorWSS4J.java:354)
       * </pre>
       *
       * Failed to close object org.apache.wss4j.common.util.AttachmentUtils$1
       *
       * <pre>
       * java.lang.IllegalStateException: Cipher not initialized
      at javax.crypto.Cipher.checkCipherState(Cipher.java:1749) ~[?:1.8.0_242]
      at javax.crypto.Cipher.doFinal(Cipher.java:2044) ~[?:1.8.0_242]
      at javax.crypto.CipherInputStream.close(CipherInputStream.java:330) ~[?:1.8.0_242]
      at com.helger.commons.io.stream.StreamHelper.close(StreamHelper.java:163) ~[ph-commons-9.4.7.jar:9.4.7]
      at com.helger.commons.io.stream.StreamHelper.copyInputStreamToOutputStream(StreamHelper.java:337) ~[ph-commons-9.4.7.jar:9.4.7]
      at com.helger.commons.io.stream.StreamHelper.copyInputStreamToOutputStreamAndCloseOS(StreamHelper.java:429) ~[ph-commons-9.4.7.jar:9.4.7]
      at com.helger.phase4.servlet.soap.SOAPHeaderElementProcessorWSS4J._verifyAndDecrypt(SOAPHeaderElementProcessorWSS4J.java:187) ~[classes/:?]
       * </pre>
       *
       * Error processing the WSSecurity Header
       *
       * <pre>
      org.apache.wss4j.common.ext.WSSecurityException: Error during certificate path validation: No trusted certs found
      at org.apache.wss4j.common.crypto.Merlin.verifyTrust(Merlin.java:816) ~[task/:?]
      at org.apache.wss4j.common.crypto.Merlin.verifyTrust(Merlin.java:906) ~[task/:?]
      at org.apache.wss4j.dom.validate.SignatureTrustValidator.verifyTrustInCerts(SignatureTrustValidator.java:109) ~[task/:?]
      at org.apache.wss4j.dom.validate.SignatureTrustValidator.validate(SignatureTrustValidator.java:64) ~[task/:?]
      at org.apache.wss4j.dom.processor.SignatureProcessor.handleToken(SignatureProcessor.java:189) ~[task/:?]
      at org.apache.wss4j.dom.engine.WSSecurityEngine.processSecurityHeader(WSSecurityEngine.java:340) ~[task/:?]
      at org.apache.wss4j.dom.engine.WSSecurityEngine.processSecurityHeader(WSSecurityEngine.java:251) ~[task/:?]
      at com.helger.phase4.servlet.soap.SOAPHeaderElementProcessorWSS4J._verifyAndDecrypt(SOAPHeaderElementProcessorWSS4J.java:128) ~[task/:?]
       * </pre>
       *
       * If the SMP provided AP certificate does not match the configured one:
       *
       * <pre>
      org.apache.wss4j.common.ext.WSSecurityException: Cannot find key for certificate
      at org.apache.wss4j.dom.processor.EncryptedKeyProcessor.getPrivateKey(EncryptedKeyProcessor.java:269) ~[wss4j-ws-security-dom-2.3.1.jar:2.3.1]
      at org.apache.wss4j.dom.processor.EncryptedKeyProcessor.handleToken(EncryptedKeyProcessor.java:225) ~[wss4j-ws-security-dom-2.3.1.jar:2.3.1]
      at org.apache.wss4j.dom.processor.EncryptedKeyProcessor.handleToken(EncryptedKeyProcessor.java:90) ~[wss4j-ws-security-dom-2.3.1.jar:2.3.1]
      at org.apache.wss4j.dom.engine.WSSecurityEngine.processSecurityHeader(WSSecurityEngine.java:340) ~[wss4j-ws-security-dom-2.3.1.jar:2.3.1]
      at org.apache.wss4j.dom.engine.WSSecurityEngine.processSecurityHeader(WSSecurityEngine.java:251) ~[wss4j-ws-security-dom-2.3.1.jar:2.3.1]
      at com.helger.phase4.servlet.soap.SOAPHeaderElementProcessorWSS4J._verifyAndDecrypt(SOAPHeaderElementProcessorWSS4J.java:128) ~[phase4-lib-1.3.1.jar:1.3.1]
       * </pre>
       */

      // Decryption or Signature check failed
      String sDetails = "Error processing the WSSecurity Header";
      if (ex instanceof final WSSecurityException aWSSecEx)
      {
        sDetails += " (WS Security error: " + aWSSecEx.getErrorCode () + ")";
      }

      LOGGER.error (sDetails, ex);
      // TODO we need a way to differentiate signature and decrypt
      // WSSecurityException provides no such thing
      aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_FAILED_DECRYPTION.errorBuilder (aLocale)
                                                                           .errorDetail (sDetails, ex)
                                                                           .build ());
      aIncomingState.setSoapWSS4JException (ex);
      return ESuccess.FAILURE;
    }
    catch (final IOException ex)
    {
      // Decryption or Signature check failed
      final String sDetails = "IO error processing the WSSSecurity Header";
      LOGGER.error (sDetails, ex);
      aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_OTHER.errorBuilder (aLocale)
                                                               .errorDetail (sDetails, ex)
                                                               .build ());
      aIncomingState.setSoapWSS4JException (ex);
      return ESuccess.FAILURE;
    }
  }

  @NonNull
  public ESuccess processHeaderElement (@NonNull final Document aSoapDoc,
                                        @NonNull final Element aSecurityNode,
                                        @NonNull final ICommonsList <WSS4JAttachment> aAttachments,
                                        @NonNull final AS4IncomingMessageState aIncomingState,
                                        @NonNull final AS4ErrorList aProcessingErrorMessagesTarget)
  {
    // Remember the crypto factories used for this message
    aIncomingState.setCryptoFactorySign (m_aCryptoFactorySign);
    aIncomingState.setCryptoFactoryCrypt (m_aCryptoFactoryCrypt);

    // Make sure a PMode is selected
    IPMode aPMode = aIncomingState.getPMode ();
    if (aPMode == null)
    {
      aPMode = m_aFallbackPModeProvider.get ();
      if (aPMode == null)
        throw new IllegalStateException ("No PMode contained in AS4 state - seems like Ebms3 Messaging header is missing!");
    }

    // Default is Leg 1, gets overwritten when a reference to a message id
    // exists and then uses leg2
    final Locale aLocale = aIncomingState.getLocale ();

    PModeLeg aPModeLeg = aPMode.getLeg1 ();
    final Ebms3UserMessage aUserMessage = aIncomingState.getEbmsUserMessage ();
    if (aUserMessage != null && StringHelper.isNotEmpty (aUserMessage.getMessageInfo ().getRefToMessageId ()))
      aPModeLeg = aPMode.getLeg2 ();

    // Does security - leg part checks if not <code>null</code>
    if (aPModeLeg.hasSecurity ())
    {
      // Get Signature Algorithm
      Element aSignedNode = XMLHelper.getFirstChildElementOfName (aSecurityNode, CAS4.DS_NS, "Signature");
      if (aSignedNode != null)
      {
        // Go through the security nodes to find the algorithm attribute
        aSignedNode = XMLHelper.getFirstChildElementOfName (aSignedNode, CAS4.DS_NS, "SignedInfo");
        final Element aSignatureAlgorithm = XMLHelper.getFirstChildElementOfName (aSignedNode,
                                                                                  CAS4.DS_NS,
                                                                                  "SignatureMethod");

        // Get Signing algorithm
        String sAlgorithm = aSignatureAlgorithm == null ? null : aSignatureAlgorithm.getAttribute ("Algorithm");
        final ECryptoAlgorithmSign eSignAlgo = ECryptoAlgorithmSign.getFromURIOrNull (sAlgorithm);
        if (eSignAlgo == null)
        {
          final String sDetails = "Error processing the Security Header, your signing algorithm '" +
                                  sAlgorithm +
                                  "' is incorrect. Expected one of the following '" +
                                  Arrays.toString (ECryptoAlgorithmSign.values ()) +
                                  "' algorithms";
          LOGGER.error (LogEscapeHelper.getEscaped (sDetails));
          aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_FAILED_AUTHENTICATION.errorBuilder (aLocale)
                                                                                   .errorDetail (sDetails)
                                                                                   .build ());
          return ESuccess.FAILURE;
        }
        if (LOGGER.isDebugEnabled ())
          LOGGER.debug ("Using signature algorithm " + eSignAlgo);

        // Get Signature Digest Algorithm
        aSignedNode = XMLHelper.getFirstChildElementOfName (aSignedNode, CAS4.DS_NS, "Reference");
        aSignedNode = XMLHelper.getFirstChildElementOfName (aSignedNode, CAS4.DS_NS, "DigestMethod");
        sAlgorithm = aSignedNode == null ? null : aSignedNode.getAttribute ("Algorithm");
        final ECryptoAlgorithmSignDigest eSignDigestAlgo = ECryptoAlgorithmSignDigest.getFromURIOrNull (sAlgorithm);
        if (eSignDigestAlgo == null)
        {
          final String sDetails = "Error processing the Security Header - the signing digest algorithm is incorrect." +
                                  " Expected one of the following algorithms: '" +
                                  Arrays.toString (ECryptoAlgorithmSignDigest.values ()) +
                                  "'";
          LOGGER.error (sDetails);
          aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_FAILED_AUTHENTICATION.errorBuilder (aLocale)
                                                                                   .errorDetail (sDetails)
                                                                                   .build ());
          return ESuccess.FAILURE;
        }

        if (LOGGER.isDebugEnabled ())
          LOGGER.debug ("Using signature digest algorithm " + eSignDigestAlgo);
      }

      // Check attachment validity only if a PartInfo element is available
      if (aUserMessage != null)
      {
        final boolean bBodyPayloadPresent = aIncomingState.isSoapBodyPayloadPresent ();

        if (aAttachments.isNotEmpty ())
        {
          if (aUserMessage.getPayloadInfo () == null)
          {
            final String sDetails = "The usermessage contains no PayloadInfo even though at least one attachment is present";
            LOGGER.error (sDetails);
            aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_VALUE_INCONSISTENT.errorBuilder (aLocale)
                                                                                  .errorDetail (sDetails)
                                                                                  .build ());
            return ESuccess.FAILURE;
          }

          // Check index once at the beginning to avoid an IndexOutOfBoundsExeption afterwards
          // Check only the attachments - because there are good reasons why a SOAP Body may not
          // lead to a PartInfo
          if (aAttachments.size () > aUserMessage.getPayloadInfo ().getPartInfoCount ())
          {
            final String sDetails = "The usermessage contains too little part information elements (" +
                                    aUserMessage.getPayloadInfo ().getPartInfoCount () +
                                    ") compared to the number of attachments (" +
                                    aAttachments.size () +
                                    ")";
            LOGGER.error (sDetails);
            aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_VALUE_INCONSISTENT.errorBuilder (aLocale)
                                                                                  .errorDetail (sDetails)
                                                                                  .build ());
            return ESuccess.FAILURE;
          }
        }

        // Check if Attachment IDs are the same
        for (int i = 0; i < aAttachments.size (); i++)
        {
          // Get "Content-ID" header
          String sAttachmentID = aAttachments.get (i).getHeaders ().get (AttachmentUtils.MIME_HEADER_CONTENT_ID);
          if (StringHelper.isEmpty (sAttachmentID))
          {
            final String sDetails = "The provided attachment ID in the 'Content-ID' header may not be empty.";
            LOGGER.error (sDetails);
            aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_VALUE_INCONSISTENT.errorBuilder (aLocale)
                                                                                  .errorDetail (sDetails)
                                                                                  .build ());
            return ESuccess.FAILURE;
          }

          // Starts with "<attachment="?
          if (!sAttachmentID.startsWith (WSS4JAttachment.CONTENT_ID_PREFIX))
          {
            final String sDetails = "The provided attachment ID '" +
                                    sAttachmentID +
                                    "' in the 'Content-ID' header does not start with the required prefix '" +
                                    WSS4JAttachment.CONTENT_ID_PREFIX +
                                    "'";
            LOGGER.error (LogEscapeHelper.getEscaped (sDetails));
            aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_VALUE_INCONSISTENT.errorBuilder (aLocale)
                                                                                  .errorDetail (sDetails)
                                                                                  .build ());
            return ESuccess.FAILURE;
          }

          // Ends with ">"?
          if (!sAttachmentID.endsWith (WSS4JAttachment.CONTENT_ID_SUFFIX))
          {
            final String sDetails = "The provided attachment ID '" +
                                    sAttachmentID +
                                    "' in the 'Content-ID' header does not end with the required suffix '" +
                                    WSS4JAttachment.CONTENT_ID_SUFFIX +
                                    "'";
            LOGGER.error (LogEscapeHelper.getEscaped (sDetails));
            aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_VALUE_INCONSISTENT.errorBuilder (aLocale)
                                                                                  .errorDetail (sDetails)
                                                                                  .build ());
            return ESuccess.FAILURE;
          }

          // Strip prefix and suffix
          sAttachmentID = sAttachmentID.substring (WSS4JAttachment.CONTENT_ID_PREFIX.length (),
                                                   sAttachmentID.length () -
                                                                                                WSS4JAttachment.CONTENT_ID_SUFFIX.length ());
          // Add +1 because the payload has index 0
          final int nPartInfoIdx = (bBodyPayloadPresent ? 1 : 0) + i;
          final String sHref = aUserMessage.getPayloadInfo ().getPartInfoAtIndex (nPartInfoIdx).getHref ();
          if (!sHref.contains (sAttachmentID))
          {
            final String sDetails = "The usermessage part information '" +
                                    sHref +
                                    "' does not reference the respective attachment ID '" +
                                    sAttachmentID +
                                    "'";
            LOGGER.error (LogEscapeHelper.getEscaped (sDetails));
            aProcessingErrorMessagesTarget.add (EEbmsError.EBMS_VALUE_INCONSISTENT.errorBuilder (aLocale)
                                                                                  .errorDetail (sDetails)
                                                                                  .build ());
            return ESuccess.FAILURE;
          }
        }
      }

      final ESuccess eSuccess;
      if (AS4Configuration.isWSS4JSynchronizedSecurity ())
      {
        // Use static WSSConfig creation
        eSuccess = WSSSynchronizer.call (() -> _verifyAndDecrypt (aSoapDoc,
                                                                  aAttachments,
                                                                  aIncomingState,
                                                                  aProcessingErrorMessagesTarget,
                                                                  WSSConfigManager::createStaticWSSConfig));
      }
      else
      {
        // Use instance-based WSSConfig creation
        eSuccess = _verifyAndDecrypt (aSoapDoc,
                                      aAttachments,
                                      aIncomingState,
                                      aProcessingErrorMessagesTarget,
                                      WSSConfigManager.getInstance ()::createWSSConfig);
      }
      if (eSuccess.isFailure ())
        return ESuccess.FAILURE;
    }
    else
    {
      if (LOGGER.isDebugEnabled ())
        LOGGER.debug ("PMode leg has no security defined - skipping Verification and Decryption step");
    }

    return ESuccess.SUCCESS;
  }
}
