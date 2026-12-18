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
package com.helger.phase4.incoming;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import javax.xml.namespace.QName;

import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpResponse;
import org.apache.wss4j.common.ext.WSSecurityException;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.w3c.dom.Document;
import org.w3c.dom.Element;
import org.w3c.dom.Node;

import com.helger.annotation.WillClose;
import com.helger.annotation.WillNotClose;
import com.helger.annotation.concurrent.Immutable;
import com.helger.annotation.style.VisibleForTesting;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.io.iface.IHasInputStream;
import com.helger.base.io.nonblocking.NonBlockingByteArrayInputStream;
import com.helger.base.io.stream.HasInputStream;
import com.helger.base.io.stream.StreamHelper;
import com.helger.base.log.LogEscapeHelper;
import com.helger.base.spi.ServiceLoaderHelper;
import com.helger.base.state.ESuccess;
import com.helger.base.string.StringHelper;
import com.helger.base.string.StringImplode;
import com.helger.base.wrapper.Wrapper;
import com.helger.collection.CollectionFind;
import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.ICommonsList;
import com.helger.collection.commons.ICommonsOrderedMap;
import com.helger.diagnostics.error.IError;
import com.helger.diagnostics.error.list.ErrorList;
import com.helger.http.CHttp;
import com.helger.http.CHttpHeader;
import com.helger.http.header.HttpHeaderMap;
import com.helger.io.file.FileHelper;
import com.helger.mime.IMimeType;
import com.helger.mime.parse.MimeTypeParser;
import com.helger.phase4.CAS4;
import com.helger.phase4.attachment.AS4DecompressException;
import com.helger.phase4.attachment.AS4DecompressLimitInputStream;
import com.helger.phase4.attachment.AS4IncomingMimePart;
import com.helger.phase4.attachment.AS4SizeLimitException;
import com.helger.phase4.attachment.AS4SizeLimitedInputStream;
import com.helger.phase4.attachment.EAS4CompressionMode;
import com.helger.phase4.attachment.IAS4IncomingAttachmentFactory;
import com.helger.phase4.attachment.WSS4JAttachment;
import com.helger.phase4.config.AS4Configuration;
import com.helger.phase4.crypto.IAS4CryptoFactory;
import com.helger.phase4.dump.AS4DumpManager;
import com.helger.phase4.dump.IAS4IncomingDumper;
import com.helger.phase4.ebms3header.Ebms3Error;
import com.helger.phase4.ebms3header.Ebms3PartInfo;
import com.helger.phase4.ebms3header.Ebms3Property;
import com.helger.phase4.ebms3header.Ebms3PullRequest;
import com.helger.phase4.ebms3header.Ebms3Receipt;
import com.helger.phase4.ebms3header.Ebms3SignalMessage;
import com.helger.phase4.ebms3header.Ebms3UserMessage;
import com.helger.phase4.error.AS4ErrorList;
import com.helger.phase4.incoming.crypto.IAS4IncomingSecurityConfiguration;
import com.helger.phase4.incoming.soap.AS4SingleSoapHeader;
import com.helger.phase4.incoming.soap.CAS4Soap;
import com.helger.phase4.incoming.soap.ISoapHeaderElementProcessor;
import com.helger.phase4.incoming.soap.SoapHeaderElementProcessorRegistry;
import com.helger.phase4.incoming.spi.IAS4IncomingMessageProcessingStatusSPI;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.mgr.MetaAS4Manager;
import com.helger.phase4.model.AS4Helper;
import com.helger.phase4.model.ESoapVersion;
import com.helger.phase4.model.error.EEbmsError;
import com.helger.phase4.model.message.MessageHelperMethods;
import com.helger.phase4.model.pmode.IPMode;
import com.helger.phase4.model.pmode.leg.PModeLeg;
import com.helger.phase4.model.pmode.leg.PModeLegSecurity;
import com.helger.phase4.model.pmode.resolve.IAS4PModeResolver;
import com.helger.phase4.profile.EAS4ProfileSecurityRequirement;
import com.helger.phase4.profile.IAS4Profile;
import com.helger.phase4.profile.IAS4ProfileValidator;
import com.helger.phase4.profile.IAS4ProfileValidator.EAS4ProfileValidationMode;
import com.helger.phase4.profile.IAS4ProfileValidator.ESignedPart;
import com.helger.phase4.util.AS4ResourceHelper;
import com.helger.phase4.util.AS4XMLHelper;
import com.helger.phase4.util.MarkableFileInputStream;
import com.helger.phase4.util.Phase4Exception;
import com.helger.phase4.util.Phase4IncomingException;
import com.helger.web.multipart.MultipartProgressNotifier;
import com.helger.web.multipart.MultipartStream;
import com.helger.web.multipart.MultipartStream.MultipartItemInputStream;
import com.helger.xml.ChildElementIterator;
import com.helger.xml.XMLHelper;
import com.helger.xml.sax.WrappedCollectingSAXErrorHandler;
import com.helger.xml.serialize.read.DOMReader;
import com.helger.xml.serialize.read.DOMReaderSettings;

import jakarta.mail.MessagingException;

/**
 * Utility methods for incoming AS4 messages.
 *
 * @author Philip Helger
 * @since v0.9.7
 */
@Immutable
public final class AS4IncomingHandler
{
  /**
   * Callback interface for handling the parsing result.
   *
   * @author Philip Helger
   */
  public interface IAS4ParsedMessageCallback
  {
    /**
     * Callback method
     *
     * @param aHttpHeaders
     *        Incoming HTTP headers. Never <code>null</code> but maybe empty.
     * @param aSoapDocument
     *        Parsed SOAP document. Never <code>null</code>.
     * @param eSoapVersion
     *        SOAP version in use. Never <code>null</code>.
     * @param aIncomingAttachments
     *        Incoming attachments. Never <code>null</code> but maybe empty.
     * @throws WSSecurityException
     *         In case of WSS4J errors
     * @throws MessagingException
     *         In case of MIME errors
     * @throws Phase4Exception
     *         In case of a processing error (since 0.9.11)
     */
    void handle (@NonNull HttpHeaderMap aHttpHeaders,
                 @NonNull Document aSoapDocument,
                 @NonNull ESoapVersion eSoapVersion,
                 @NonNull ICommonsList <WSS4JAttachment> aIncomingAttachments) throws WSSecurityException, MessagingException, Phase4Exception;
  }

  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (AS4IncomingHandler.class);

  private AS4IncomingHandler ()
  {}

  private static boolean _isNonSuccessHttpResponse (@NonNull final IAS4IncomingMessageMetadata aIncomingMessageMetadata)
  {
    // Only response-mode messages carry a response HTTP status code. A
    // non-success status code (>= 300) on an unparseable body typically
    // indicates an infrastructure error page rather than an AS4 protocol
    // violation (see issue #378)
    return aIncomingMessageMetadata.hasResponseHttpStatusCode () &&
           aIncomingMessageMetadata.getResponseHttpStatusCode () >= CHttp.HTTP_MULTIPLE_CHOICES;
  }

  public static void parseAS4Message (@NonNull final IAS4IncomingAttachmentFactory aIAF,
                                      @NonNull @WillNotClose final AS4ResourceHelper aResHelper,
                                      @NonNull final IAS4IncomingMessageMetadata aIncomingMessageMetadata,
                                      @NonNull @WillClose final InputStream aPayloadIS,
                                      @NonNull final HttpHeaderMap aHttpHeaders,
                                      @NonNull final IAS4ParsedMessageCallback aParsedMessageCallback,
                                      @Nullable final IAS4IncomingDumper aIncomingDumper) throws Phase4Exception, IOException, MessagingException, WSSecurityException
  {
    ValueEnforcer.notNull (aIAF, "IncomingAttachmentFactory");
    ValueEnforcer.notNull (aResHelper, "ResHelper");
    ValueEnforcer.notNull (aIncomingMessageMetadata, "IncomingMessageMetadata");
    ValueEnforcer.notNull (aPayloadIS, "PayloadIS");
    ValueEnforcer.notNull (aHttpHeaders, "aHttpHeaders");
    ValueEnforcer.notNull (aParsedMessageCallback, "ParsedMessageCallback");

    LOGGER.info ("phase4 --- parsemessage:start");

    // Load all SPIs
    final List <IAS4IncomingMessageProcessingStatusSPI> aStatusSPIs = ServiceLoaderHelper.getAllSPIImplementations (IAS4IncomingMessageProcessingStatusSPI.class);
    for (final IAS4IncomingMessageProcessingStatusSPI aStatusSPI : aStatusSPIs)
      try
      {
        aStatusSPI.onMessageProcessingStarted (aIncomingMessageMetadata);
      }
      catch (final Exception ex)
      {
        LOGGER.error ("IAS4IncomingMessageProcessingStatusSPI.onMessageProcessingStarted failed. SPI=" +
                      aStatusSPI +
                      "; MessageMetadata=" +
                      LogEscapeHelper.getEscaped (aIncomingMessageMetadata.toString ()),
                      ex);
      }

    // Fallback to global dumper if none is provided
    final IAS4IncomingDumper aRealIncomingDumper = aIncomingDumper != null ? aIncomingDumper
                                                                           : AS4DumpManager.getIncomingDumper ();
    Document aSoapDocument = null;
    ESoapVersion eSoapVersion = null;
    final ICommonsList <WSS4JAttachment> aIncomingAttachments = new CommonsArrayList <> ();
    final Wrapper <OutputStream> aDumpOSHolder = new Wrapper <> ();
    Exception aCaughtException = null;

    try
    {
      // Determine content type
      final String sContentType = aHttpHeaders.getFirstHeaderValue (CHttpHeader.CONTENT_TYPE);
      if (StringHelper.isEmpty (sContentType))
        throw new Phase4IncomingException ("Content-Type header is missing").setHttpStatusCode (CAS4Soap.HTTP_STATUS_CODE_SENDER)
                                                                            .setRetryFeasible (false);

      if (LOGGER.isDebugEnabled ())
        LOGGER.debug ("Received Content-Type string: '" + LogEscapeHelper.getEscaped (sContentType) + "'");
      final IMimeType aContentType = MimeTypeParser.safeParseMimeType (sContentType);
      if (LOGGER.isDebugEnabled ())
        LOGGER.debug ("Received Content-Type object: " + LogEscapeHelper.getEscaped (String.valueOf (aContentType)));
      if (aContentType == null)
        throw new Phase4IncomingException ("Failed to parse Content-Type '" + sContentType + "'").setHttpStatusCode (CAS4Soap.HTTP_STATUS_CODE_SENDER)
                                                                                                 .setRetryFeasible (false);
      final IMimeType aPlainContentType = aContentType.getCopyWithoutParameters ();

      final ErrorList aXSDErrorList = new ErrorList ();

      // Limit the overall size of the incoming message (see issue #318)
      try (final AS4SizeLimitedInputStream aLimitedPayloadIS = new AS4SizeLimitedInputStream (aPayloadIS,
                                                                                              "The incoming message",
                                                                                              AS4Configuration.getIncomingMaxMessageSizeBytes ()))
      {
        if (aPlainContentType.equals (AS4RequestHandler.MT_MULTIPART_RELATED))
        {
          // MIME message
          if (LOGGER.isDebugEnabled ())
            LOGGER.debug ("Received MIME message");

          final String sBoundary = aContentType.getParameterValueWithName ("boundary");
          if (StringHelper.isEmpty (sBoundary))
            throw new Phase4IncomingException ("Content-Type '" + sContentType + "' misses 'boundary' parameter")
                                                                                                                 .setRetryFeasible (false);

          if (LOGGER.isDebugEnabled ())
            LOGGER.debug ("MIME Boundary: '" + LogEscapeHelper.getEscaped (sBoundary) + "'");

          // Ensure the stream gets closed correctly
          // This methods opens the stream for the incoming dump
          // Note: This closes the incoming dump stream, when InputStream is
          // closed
          try (final InputStream aRequestIS = AS4DumpManager.getIncomingDumpAwareInputStream (aRealIncomingDumper,
                                                                                              aLimitedPayloadIS,
                                                                                              aIncomingMessageMetadata,
                                                                                              aHttpHeaders,
                                                                                              aDumpOSHolder))
          {
            // PARSING MIME Message via MultipartStream
            final MultipartStream aMulti = new MultipartStream (aRequestIS,
                                                                sBoundary.getBytes (StandardCharsets.ISO_8859_1),
                                                                (MultipartProgressNotifier) null);
            final int nMaxPartHeaderSizeBytes = AS4Configuration.getIncomingMimeMaxPartHeaderSizeBytes ();
            final int nMaxAttachmentCount = AS4Configuration.getIncomingMaxAttachmentCount ();
            final long nMaxAttachmentSizeBytes = AS4Configuration.getIncomingAttachmentMaxSizeBytes ();

            int nIndex = 0;
            while (true)
            {
              final boolean bHasNextPart = nIndex == 0 ? aMulti.skipPreamble () : aMulti.readBoundary ();
              if (!bHasNextPart)
                break;

              if (LOGGER.isDebugEnabled ())
                LOGGER.debug ("Found MIME part #" + nIndex);

              // MIME part #0 is the SOAP document - all others are attachments
              // (see issue #318)
              if (nMaxAttachmentCount >= 0 && nIndex > nMaxAttachmentCount)
                throw new AS4SizeLimitException ("The incoming message contains more than the maximum allowed number of " +
                                                 nMaxAttachmentCount +
                                                 " attachments");

              try (final MultipartItemInputStream aBodyPartIS = aMulti.createInputStream ())
              {
                // Limit the size of a single attachment (see issue #318)
                final InputStream aPartIS = nIndex == 0 ? aBodyPartIS
                                                        : new AS4SizeLimitedInputStream (aBodyPartIS,
                                                                                         "The incoming attachment #" +
                                                                                                      nIndex,
                                                                                         nMaxAttachmentSizeBytes);

                // Read the headers only - the content stays on the stream and is
                // consumed in a streaming way (see issue #382)
                final AS4IncomingMimePart aMimePart = AS4IncomingMimePart.parse (aPartIS, nMaxPartHeaderSizeBytes);

                if (nIndex == 0)
                {
                  // First MIME part -> SOAP document
                  if (LOGGER.isDebugEnabled ())
                    LOGGER.debug ("Parsing first MIME part as SOAP document");

                  // Read SOAP document
                  aSoapDocument = DOMReader.readXMLDOM (aMimePart.getDecodedContentStream (),
                                                        new DOMReaderSettings ().setErrorHandler (new WrappedCollectingSAXErrorHandler (aXSDErrorList)));

                  IMimeType aPlainPartMT = MimeTypeParser.safeParseMimeType (aMimePart.getContentType ());
                  if (aPlainPartMT != null)
                    aPlainPartMT = aPlainPartMT.getCopyWithoutParameters ();

                  // Determine SOAP version from MIME part content type
                  eSoapVersion = ESoapVersion.getFromMimeTypeOrNull (aPlainPartMT);
                  if (eSoapVersion != null && LOGGER.isDebugEnabled ())
                    LOGGER.debug ("Determined SOAP version " + eSoapVersion + " from Content-Type");

                  if (eSoapVersion == null && aSoapDocument != null)
                  {
                    // Determine SOAP version from the read document
                    final String sNamespaceURI = XMLHelper.getNamespaceURI (aSoapDocument);
                    eSoapVersion = ESoapVersion.getFromNamespaceURIOrNull (sNamespaceURI);
                    if (eSoapVersion != null)
                    {
                      if (LOGGER.isDebugEnabled ())
                        LOGGER.debug ("Determined SOAP version " +
                                      eSoapVersion +
                                      " from XML root element namespace URI '" +
                                      LogEscapeHelper.getEscaped (sNamespaceURI) +
                                      "'");
                    }
                    else
                      LOGGER.warn ("Failed to determine SOAP version from XML root element namespace URI '" +
                                   LogEscapeHelper.getEscaped (sNamespaceURI) +
                                   "'");
                  }
                }
                else
                {
                  // MIME Attachment (index is gt 0)
                  if (LOGGER.isDebugEnabled ())
                    LOGGER.debug ("Parsing MIME part #" + nIndex + " as attachment");

                  final WSS4JAttachment aAttachment = aIAF.createAttachment (aMimePart, aResHelper);
                  aIncomingAttachments.add (aAttachment);
                }
              }
              catch (final MessagingException ex)
              {
                // Happens e.g. if the header section of the MIME part exceeds the
                // configured maximum size or if an unknown
                // Content-Transfer-Encoding is used. This is a problem of the
                // message itself, so retrying is pointless (see issue #382)
                throw new Phase4IncomingException ("Failed to parse MIME part #" + nIndex, ex).setHttpStatusCode (CAS4Soap.HTTP_STATUS_CODE_SENDER)
                                                                                              .setRetryFeasible (false);
              }
              nIndex++;
            }
          }
          if (LOGGER.isDebugEnabled ())
            LOGGER.debug ("Read MIME message with " + aIncomingAttachments.size () + " attachment(s)");
        }
        else
        {
          if (LOGGER.isDebugEnabled ())
            LOGGER.debug ("Received plain message");

          // Expect plain SOAP - read whole request to DOM
          // This methods opens the stream for the incoming dump
          // Note: this may require a huge amount of memory for large requests
          // Note: This closes the incoming dump stream, when InputStream is
          // closed
          aSoapDocument = DOMReader.readXMLDOM (AS4DumpManager.getIncomingDumpAwareInputStream (aRealIncomingDumper,
                                                                                                aLimitedPayloadIS,
                                                                                                aIncomingMessageMetadata,
                                                                                                aHttpHeaders,
                                                                                                aDumpOSHolder),
                                                new DOMReaderSettings ().setErrorHandler (new WrappedCollectingSAXErrorHandler (aXSDErrorList)));

          if (LOGGER.isDebugEnabled ())
          {
            if (aSoapDocument != null)
              LOGGER.debug ("Successfully parsed payload as XML");
            else
              LOGGER.debug ("Failed to parse payload as XML");
          }

          if (aSoapDocument != null)
          {
            // Determine SOAP version from the read document
            final String sNamespaceURI = XMLHelper.getNamespaceURI (aSoapDocument);
            eSoapVersion = ESoapVersion.getFromNamespaceURIOrNull (sNamespaceURI);
            if (eSoapVersion != null)
            {
              if (LOGGER.isDebugEnabled ())
                LOGGER.debug ("Determined SOAP version " +
                              eSoapVersion +
                              " from XML root element namespace URI '" +
                              LogEscapeHelper.getEscaped (sNamespaceURI) +
                              "'");
            }
            else
              LOGGER.warn ("Failed to determine SOAP version from XML root element namespace URI '" +
                           LogEscapeHelper.getEscaped (sNamespaceURI) +
                           "'");
          }

          if (eSoapVersion == null)
          {
            // Determine SOAP version from content type
            eSoapVersion = ESoapVersion.getFromMimeTypeOrNull (aPlainContentType);
            if (eSoapVersion != null)
            {
              if (LOGGER.isDebugEnabled ())
                LOGGER.debug ("Determined SOAP version " +
                              eSoapVersion +
                              " from Content-Type '" +
                              LogEscapeHelper.getEscaped (aPlainContentType.getAsString ()) +
                              "'");
            }
            else
              LOGGER.warn ("Failed to determine SOAP version from Content-Type '" +
                           LogEscapeHelper.getEscaped (aPlainContentType.getAsString ()) +
                           "'");
          }
        }

        // DOMReader silently swallows the exception thrown by the size limited
        // stream, so the limit must be re-checked explicitly (see issue #318)
        if (aLimitedPayloadIS.isLimitExceeded ())
        {
          throw new AS4SizeLimitException (aLimitedPayloadIS.getWhat () +
                                           " exceeds the maximum allowed size of " +
                                           aLimitedPayloadIS.getMaxBytes () +
                                           " bytes");
        }

        if (aSoapDocument == null || aXSDErrorList.containsAtLeastOneError ())
        {
          // We don't have a SOAP document
          final StringBuilder aErrorMessage = new StringBuilder ();
          aErrorMessage.append (eSoapVersion == null ? "Failed to parse incoming message as XML!"
                                                     : "Failed to parse incoming SOAP " +
                                                       eSoapVersion.getVersion () +
                                                       " document!");
          if (aXSDErrorList.isNotEmpty ())
          {
            aErrorMessage.append (" Technical details:");
            for (final IError aError : aXSDErrorList)
              aErrorMessage.append ('\n').append (LogEscapeHelper.getEscaped (aError.getAsStringLocaleIndepdent ()));
          }

          // Don't throw an exception, so that a custom response status code can be returned
          if (false)
            throw new Phase4IncomingException (aErrorMessage.toString ()).setRetryFeasible (false);

          // If this is the response to an outgoing message and the peer used a
          // non-success HTTP status code, an unparseable body is most likely an
          // infrastructure error page (e.g. from a load balancer or reverse proxy)
          // rather than an AS4 protocol violation - log it as a warning only (see
          // issue #378)
          if (_isNonSuccessHttpResponse (aIncomingMessageMetadata))
            LOGGER.warn (aErrorMessage.toString ());
          else
            LOGGER.error (aErrorMessage.toString ());
        }
        else
          if (eSoapVersion == null)
          {
            // We're missing a SOAP version
            final String sMsg = "Failed to determine SOAP version of XML document!";

            // Don't throw an exception, so that a custom response status code can be returned
            if (false)
              throw new Phase4IncomingException (sMsg).setRetryFeasible (false);

            // See issue #378 - a non-success HTTP response body is most likely an
            // infrastructure error page rather than a protocol violation
            if (_isNonSuccessHttpResponse (aIncomingMessageMetadata))
              LOGGER.warn (sMsg);
            else
              LOGGER.error (sMsg);
          }
          else
          {
            // Main processing of parsed message
            aParsedMessageCallback.handle (aHttpHeaders, aSoapDocument, eSoapVersion, aIncomingAttachments);
          }
      }
    }
    catch (final AS4SizeLimitException ex)
    {
      // One of the configured size limits was exceeded. This is a problem of
      // the message itself, so retrying is pointless (see issue #318)
      final Phase4Exception aNewEx = new Phase4IncomingException (ex.getMessage (), ex).setHttpStatusCode (CAS4Soap.HTTP_STATUS_CODE_SENDER)
                                                                                       .setRetryFeasible (false);
      // Remember for callback
      aCaughtException = aNewEx;
      throw aNewEx;
    }
    catch (final Phase4Exception | IOException | MessagingException | WSSecurityException ex)
    {
      // Remember for callback
      aCaughtException = ex;
      throw ex;
    }
    finally
    {
      // Here, the incoming dump is finally written, closed and usable
      if (aRealIncomingDumper != null && aDumpOSHolder.isSet ())
        try
        {
          aRealIncomingDumper.onEndRequest (aIncomingMessageMetadata, aCaughtException);
        }
        catch (final Exception ex)
        {
          LOGGER.error ("IncomingDumper.onEndRequest failed. Dumper=" +
                        aRealIncomingDumper +
                        "; MessageMetadata=" +
                        LogEscapeHelper.getEscaped (aIncomingMessageMetadata.toString ()),
                        ex);
        }

      // Inform interested parties about the end of processing
      for (final IAS4IncomingMessageProcessingStatusSPI aStatusSPI : aStatusSPIs)
        try
        {
          aStatusSPI.onMessageProcessingEnded (aIncomingMessageMetadata, aCaughtException);
        }
        catch (final Exception ex)
        {
          LOGGER.error ("IAS4IncomingMessageProcessingStatusSPI.onMessageProcessingEnded failed. SPI=" +
                        aStatusSPI +
                        "; MessageMetadata=" +
                        LogEscapeHelper.getEscaped (aIncomingMessageMetadata.toString ()),
                        ex);
        }

      LOGGER.info ("phase4 --- parsemessage:end");
    }
  }

  private static void _processSoapHeaderElements (@NonNull final SoapHeaderElementProcessorRegistry aRegistry,
                                                  @NonNull final Document aSoapDocument,
                                                  @NonNull final ICommonsList <WSS4JAttachment> aIncomingAttachments,
                                                  @NonNull final AS4IncomingMessageState aIncomingState,
                                                  @NonNull final AS4ErrorList aEbmsErrorMessagesTarget) throws Phase4Exception
  {
    final ESoapVersion eSoapVersion = aIncomingState.getSoapVersion ();
    final ICommonsList <AS4SingleSoapHeader> aHeadersInMessage = new CommonsArrayList <> ();
    {
      // Find SOAP header
      final Node aHeaderNode = XMLHelper.getFirstChildElementOfName (aSoapDocument.getDocumentElement (),
                                                                     eSoapVersion.getNamespaceURI (),
                                                                     eSoapVersion.getHeaderElementName ());
      if (aHeaderNode == null)
      {
        throw new Phase4IncomingException ("SOAP document is missing a Header element {" +
                                           eSoapVersion.getNamespaceURI () +
                                           "}" +
                                           eSoapVersion.getHeaderElementName ()).setHttpStatusCode (CAS4Soap.HTTP_STATUS_CODE_MUST_UNDERSTAND)
                                                                                .setRetryFeasible (false);
      }

      // Extract all header elements including their "mustUnderstand" value
      for (final Element aHeaderChild : new ChildElementIterator (aHeaderNode))
      {
        final QName aQName = XMLHelper.getQName (aHeaderChild);
        final String sMustUnderstand = aHeaderChild.getAttributeNS (eSoapVersion.getNamespaceURI (), "mustUnderstand");
        final boolean bIsMustUnderstand = eSoapVersion.getMustUnderstandValue (true).equals (sMustUnderstand);
        aHeadersInMessage.add (new AS4SingleSoapHeader (aHeaderChild, aQName, bIsMustUnderstand));
      }
    }

    final ICommonsOrderedMap <QName, ISoapHeaderElementProcessor> aAllRegisteredProcessors = aRegistry.getAllElementProcessors ();
    if (aAllRegisteredProcessors.isEmpty ())
      LOGGER.error ("No SOAP Header element processor is registered");

    // handle all headers in the order of the registered handlers!
    for (final Map.Entry <QName, ISoapHeaderElementProcessor> aEntry : aAllRegisteredProcessors.entrySet ())
    {
      final QName aQName = aEntry.getKey ();

      // Check if this message contains a header for the current handler
      final AS4SingleSoapHeader aHeader = aHeadersInMessage.findFirst (x -> aQName.equals (x.getQName ()));
      if (aHeader == null)
      {
        // no header element for current processor
        if (LOGGER.isDebugEnabled ())
          LOGGER.debug ("Message contains no SOAP header element with QName " + aQName.toString ());
        continue;
      }

      final ISoapHeaderElementProcessor aProcessor = aEntry.getValue ();
      if (LOGGER.isDebugEnabled ())
        LOGGER.debug ("Processing SOAP header element " + aQName.toString () + " with processor " + aProcessor);

      try
      {
        // Error list for this processor
        final AS4ErrorList aProcessingErrorMessagesTarget = new AS4ErrorList ();

        // Process element
        if (!aProcessor.processHeaderElement (aSoapDocument,
                                              aHeader.getNode (),
                                              aIncomingAttachments,
                                              aIncomingState,
                                              aProcessingErrorMessagesTarget).isSuccess ())
        {
          // upon failure, the element stays unprocessed and sends back a signal
          // message with the errors
          LOGGER.error ("Failed to process SOAP header element " +
                        aQName.toString () +
                        " with processor " +
                        aProcessor +
                        "; error details: " +
                        LogEscapeHelper.getEscaped (aProcessingErrorMessagesTarget.toString ()));

          // Remember all errors from this processor
          aEbmsErrorMessagesTarget.addAll (aProcessingErrorMessagesTarget);

          // Stop processing of other headers
          break;
        }
        // Mark header as processed (for mustUnderstand check)
        aHeader.setProcessed (true);
      }
      catch (final Exception ex)
      {
        // upon failure, the element stays unprocessed and sends back a signal
        // message with the errors
        final String sDetails = "Error processing SOAP header element " +
                                aQName.toString () +
                                " with processor " +
                                aProcessor;
        LOGGER.error (sDetails, ex);
        aEbmsErrorMessagesTarget.add (EEbmsError.EBMS_OTHER.errorBuilder (aIncomingState.getLocale ())
                                                           .refToMessageInError (aIncomingState.getMessageID ())
                                                           .errorDetail (sDetails, ex)
                                                           .build ());
        // Stop processing of other headers
        break;
      }
    }

    // If an error message is present, send it back gracefully

    if (aEbmsErrorMessagesTarget.isEmpty ())
    {
      // If no error occurred so far, check if all "must understand" headers were processed
      for (final AS4SingleSoapHeader aHeader : aHeadersInMessage)
        if (aHeader.isMustUnderstand () && !aHeader.isProcessed ())
          throw new Phase4IncomingException ("Required SOAP header element " +
                                             aHeader.getQName ().toString () +
                                             " could not be handled").setHttpStatusCode (CAS4Soap.HTTP_STATUS_CODE_MUST_UNDERSTAND)
                                                                     .setRetryFeasible (false);
    }
  }

  /**
   * Determine the AS4 profile to be used for the incoming message and remember it in the provided
   * state.
   *
   * @param aAS4ProfileSelector
   *        The AS4 profile selector to be used. May not be <code>null</code>.
   * @param aIncomingState
   *        The current message state. May not be <code>null</code>.
   * @return <code>null</code> if no AS4 profile ID could be determined.
   * @throws IllegalStateException
   *         If the determined AS4 profile ID is unknown.
   */
  @Nullable
  private static IAS4Profile _determineAS4Profile (@NonNull final IAS4IncomingProfileSelector aAS4ProfileSelector,
                                                   @NonNull final AS4IncomingMessageState aIncomingState)
  {
    // Determine AS4 profile ID (since 0.13.0)
    final String sProfileID = aAS4ProfileSelector.getAS4ProfileID (aIncomingState);
    if (LOGGER.isDebugEnabled ())
      LOGGER.debug ("Determined AS4 profile ID '" + LogEscapeHelper.getEscaped (sProfileID) + "' for current message");

    if (StringHelper.isEmpty (sProfileID))
    {
      if (LOGGER.isDebugEnabled ())
        LOGGER.debug ("AS4 state contains no AS4 profile ID - therefore no consistency checks are performed");
      return null;
    }

    // Resolve profile ID
    final IAS4Profile aProfile = MetaAS4Manager.getProfileMgr ().getProfileOfID (sProfileID);
    if (aProfile == null)
      throw new IllegalStateException ("The configured AS4 profile '" + sProfileID + "' does not exist.");

    aIncomingState.setAS4Profile (aProfile);
    return aProfile;
  }

  /**
   * Check if the signature of the incoming message really covers all relevant message parts.
   * Without this check, a signature over an arbitrary other element would already be sufficient to
   * let a message pass as "signed", which is the base for XML signature wrapping attacks. Which
   * message parts must be covered is defined by the AS4 profile - see
   * {@link IAS4ProfileValidator#getRequiredSignedParts(boolean)}. If no AS4 profile is set, or if
   * the profile has no validator, the generic AS4 rules of
   * {@link IAS4ProfileValidator#getDefaultRequiredSignedParts(boolean)} are used. See issues #318
   * and #392.
   *
   * @param aSoapDocument
   *        The SOAP document to check. May not be <code>null</code>.
   * @param aIncomingAttachments
   *        All incoming attachments as they were received. May not be <code>null</code> but empty.
   * @param aIncomingState
   *        The current message state. May not be <code>null</code>.
   * @param aProfile
   *        The AS4 profile of the incoming message. May be <code>null</code>.
   * @param aEbmsErrorMessagesTarget
   *        The list of EBMS errors to be filled. May not be <code>null</code>.
   */
  private static void _checkSignatureCoverage (@NonNull final Document aSoapDocument,
                                               @NonNull final ICommonsList <WSS4JAttachment> aIncomingAttachments,
                                               @NonNull final AS4IncomingMessageState aIncomingState,
                                               @Nullable final IAS4Profile aProfile,
                                               @NonNull final AS4ErrorList aEbmsErrorMessagesTarget)
  {
    final ESoapVersion eSoapVersion = aIncomingState.getSoapVersion ();
    final Element aSoapEnvelope = aSoapDocument.getDocumentElement ();
    final ICommonsList <String> aUncoveredParts = new CommonsArrayList <> ();

    // What needs to be signed is AS4 profile specific (see issue #392)
    final boolean bMessageHasAttachments = aIncomingAttachments.isNotEmpty ();
    final IAS4ProfileValidator aValidator = aProfile == null ? null : aProfile.getValidator ();
    final EnumSet <ESignedPart> aRequiredParts;
    if (aValidator != null)
      aRequiredParts = aValidator.getRequiredSignedParts (bMessageHasAttachments);
    else
      aRequiredParts = IAS4ProfileValidator.getDefaultRequiredSignedParts (bMessageHasAttachments);
    if (LOGGER.isDebugEnabled ())
      LOGGER.debug ("The signature of the incoming message must cover " + aRequiredParts);

    // The ebMS Messaging header element
    if (aRequiredParts.contains (ESignedPart.EBMS_MESSAGING))
    {
      final Element aSoapHeader = XMLHelper.getFirstChildElementOfName (aSoapEnvelope,
                                                                        eSoapVersion.getNamespaceURI (),
                                                                        eSoapVersion.getHeaderElementName ());
      final Element aMessagingElement = aSoapHeader == null ? null
                                                            : XMLHelper.getFirstChildElementOfName (aSoapHeader,
                                                                                                    CAS4.EBMS_NS,
                                                                                                    "Messaging");
      if (!aIncomingState.isElementSigned (aMessagingElement))
        aUncoveredParts.add ("the ebMS Messaging header element");
    }

    // The SOAP Body element
    if (aRequiredParts.contains (ESignedPart.SOAP_BODY))
    {
      final Element aSoapBody = XMLHelper.getFirstChildElementOfName (aSoapEnvelope,
                                                                      eSoapVersion.getNamespaceURI (),
                                                                      eSoapVersion.getBodyElementName ());
      if (!aIncomingState.isElementSigned (aSoapBody))
        aUncoveredParts.add ("the SOAP Body element");
    }

    // All attachments
    if (aRequiredParts.contains (ESignedPart.ATTACHMENTS))
      for (final WSS4JAttachment aAttachment : aIncomingAttachments)
        if (!aIncomingState.isAttachmentSigned (aAttachment.getId ()))
          aUncoveredParts.add ("the attachment with ID '" + aAttachment.getId () + "'");

    if (aUncoveredParts.isEmpty ())
    {
      if (LOGGER.isDebugEnabled ())
        LOGGER.debug ("The signature of the incoming message covers all relevant message parts");
      return;
    }

    final String sDetails = "The signature of the incoming message does not cover " +
                            StringImplode.imploder ().source (aUncoveredParts).separator (", ").build ();
    if (AS4Configuration.isIncomingSignatureRequireFullCoverage ())
    {
      LOGGER.error (LogEscapeHelper.getEscaped (sDetails) + ". Rejecting the message.");
      aEbmsErrorMessagesTarget.add (EEbmsError.EBMS_POLICY_NONCOMPLIANCE.errorBuilder (aIncomingState.getLocale ())
                                                                        .refToMessageInError (aIncomingState.getMessageID ())
                                                                        .errorDetail (sDetails)
                                                                        .build ());
    }
    else
    {
      LOGGER.warn (LogEscapeHelper.getEscaped (sDetails) +
                   ". The message is processed anyway, because the configuration property '" +
                   AS4Configuration.PROPERTY_PHASE4_INCOMING_SIGNATURE_REQUIRE_FULL_COVERAGE +
                   "' is disabled.");
    }
  }

  /**
   * Check that an incoming UserMessage was signed and/or encrypted, if the effective PMode leg
   * requires it. See issue #404.
   *
   * @param aIncomingState
   *        The current incoming message state. Must contain the effective PMode leg.
   * @param aEffectiveLeg
   *        The effective PMode leg of the incoming UserMessage. May not be <code>null</code>.
   * @param aEbmsErrorMessagesTarget
   *        The error list to fill in case the security requirements are not met.
   */
  /**
   * Check the security of an incoming UserMessage against the requirements of the AS4 profile. This
   * check is always performed and cannot be disabled via configuration.
   *
   * @param aIncomingState
   *        The incoming message state. May not be <code>null</code>.
   * @param aProfile
   *        The AS4 profile to check against. May not be <code>null</code>.
   * @param aEbmsErrorMessagesTarget
   *        The error list to add errors to. May not be <code>null</code>.
   */
  @VisibleForTesting
  static void _checkSecurityAgainstProfile (@NonNull final IAS4IncomingMessageState aIncomingState,
                                            @NonNull final IAS4Profile aProfile,
                                            @NonNull final AS4ErrorList aEbmsErrorMessagesTarget)
  {
    final String sProfile = "the AS4 profile '" + aProfile.getID () + "'";
    final ICommonsList <String> aViolations = new CommonsArrayList <> ();
    final EAS4ProfileSecurityRequirement eSign = aProfile.getIncomingSignatureRequirement ();
    if (eSign.isRequired () && !aIncomingState.isSoapSignatureChecked ())
      aViolations.add ("is not signed, but " + sProfile + " requires it");
    else
      if (eSign.isForbidden () && aIncomingState.isSoapSignatureChecked ())
        aViolations.add ("is signed, but " + sProfile + " forbids it");

    final EAS4ProfileSecurityRequirement eCrypt = aProfile.getIncomingEncryptionRequirement ();
    if (eCrypt.isRequired () && !aIncomingState.isSoapDecrypted ())
      aViolations.add ("is not encrypted, but " + sProfile + " requires it");
    else
      if (eCrypt.isForbidden () && aIncomingState.isSoapDecrypted ())
        aViolations.add ("is encrypted, but " + sProfile + " forbids it");

    for (final String sViolation : aViolations)
    {
      final String sDetails = "The incoming UserMessage " + sViolation;
      LOGGER.error (sDetails + ". Rejecting the message.");
      aEbmsErrorMessagesTarget.add (EEbmsError.EBMS_POLICY_NONCOMPLIANCE.errorBuilder (aIncomingState.getLocale ())
                                                                        .refToMessageInError (aIncomingState.getMessageID ())
                                                                        .errorDetail (sDetails)
                                                                        .build ());
    }
  }

  private static void _checkSecurityAgainstPModeLeg (@NonNull final IAS4IncomingMessageState aIncomingState,
                                                     @NonNull final PModeLeg aEffectiveLeg,
                                                     @NonNull final AS4ErrorList aEbmsErrorMessagesTarget)
  {
    final PModeLegSecurity aSecurity = aEffectiveLeg.getSecurity ();
    if (aSecurity != null)
    {
      final ICommonsList <String> aMissing = new CommonsArrayList <> ();
      if (aSecurity.hasX509SignatureAlgorithm () && !aIncomingState.isSoapSignatureChecked ())
        aMissing.add ("signed");
      if (aSecurity.hasX509EncryptionAlgorithm () && !aIncomingState.isSoapDecrypted ())
        aMissing.add ("encrypted");

      if (aMissing.isNotEmpty ())
      {
        final String sDetails = "The incoming UserMessage is not " +
                                StringImplode.imploder ().source (aMissing).separator (" and ").build () +
                                ", but the effective PMode leg requires it";
        LOGGER.error (sDetails + ". Rejecting the message.");
        aEbmsErrorMessagesTarget.add (EEbmsError.EBMS_POLICY_NONCOMPLIANCE.errorBuilder (aIncomingState.getLocale ())
                                                                          .refToMessageInError (aIncomingState.getMessageID ())
                                                                          .errorDetail (sDetails)
                                                                          .build ());
      }
    }
  }

  /**
   * Create an input stream provider that can be read multiple times, by lazily copying the data of
   * the provided single-read input stream provider to a temporary file on first access.
   *
   * @param aResHelper
   *        The resource helper to create the temporary file with. May not be <code>null</code>.
   * @param aSrcISP
   *        The single-read source input stream provider. May not be <code>null</code>.
   * @return A non-<code>null</code> input stream provider that can be read multiple times.
   */
  @NonNull
  private static IHasInputStream _createReadMultipleISP (@NonNull final AS4ResourceHelper aResHelper,
                                                         @NonNull final IHasInputStream aSrcISP)
  {
    final Wrapper <File> aTempFileWrapper = new Wrapper <> ();
    return new HasInputStream (() -> {
      try
      {
        File aTempFile = aTempFileWrapper.get ();
        if (aTempFile == null)
        {
          final InputStream aSrcIS = aSrcISP.getInputStream ();
          if (aSrcIS == null)
            throw new IllegalStateException ("Failed to create InputStream from " + aSrcISP);

          aTempFile = aResHelper.createTempFile ();
          try (final OutputStream aOS = FileHelper.getBufferedOutputStream (aTempFile))
          {
            StreamHelper.copyInputStreamToOutputStream (aSrcIS, aOS);
          }
          aTempFileWrapper.set (aTempFile);
        }
        return MarkableFileInputStream.create (aTempFile);
      }
      catch (final IOException ex)
      {
        throw new AS4DecompressException (ex);
      }
    }, true);
  }

  private static void _decompressAttachments (@NonNull final ICommonsList <WSS4JAttachment> aIncomingDecryptedAttachments,
                                              @NonNull final Ebms3UserMessage aUserMessage,
                                              @NonNull final IAS4IncomingMessageState aIncomingState)
  {
    final long nMaxDecompressedBytes = AS4Configuration.getIncomingAttachmentMaxDecompressedSizeBytes ();
    final long nMaxCompressionRatio = AS4Configuration.getIncomingAttachmentMaxCompressionRatio ();

    // For all incoming attachments
    for (final WSS4JAttachment aIncomingAttachment : aIncomingDecryptedAttachments.getClone ())
    {
      final EAS4CompressionMode eCompressionMode = aIncomingState.getAttachmentCompressionMode (aIncomingAttachment.getId ());
      if (eCompressionMode != null)
      {
        IHasInputStream aCompressedISP = aIncomingAttachment.getInputStreamProvider ();
        if (!aCompressedISP.isReadMultiple ())
        {
          // E.g. decrypted attachments can be read only once - make sure the
          // compressed data can be read multiple times: once for the
          // decompression and e.g. once for non-repudiation evidence storage
          aCompressedISP = _createReadMultipleISP (aIncomingAttachment.getResHelper (), aCompressedISP);
        }

        // Preserve the compressed data - the signature digests are calculated
        // over the compressed data, and e.g. GZIP compression is not
        // reproducible (#361)
        aIncomingAttachment.setCompressedSourceStreamProvider (aCompressedISP);

        final IHasInputStream aOldISP = aCompressedISP;
        aIncomingAttachment.setSourceStreamProvider (new HasInputStream (() -> {
          try
          {
            final InputStream aSrcIS = aOldISP.getInputStream ();
            if (aSrcIS == null)
              throw new IllegalStateException ("Failed to create InputStream from " + aOldISP);

            if (LOGGER.isDebugEnabled ())
              LOGGER.debug ("Decompressing attachment with ID '" +
                            LogEscapeHelper.getEscaped (aIncomingAttachment.getId ()) +
                            "' using " +
                            eCompressionMode);

            // Limit the decompressed size and the compression ratio, to avoid
            // decompression bombs (see issue #318)
            final AS4SizeLimitedInputStream aCompressedIS = new AS4SizeLimitedInputStream (aSrcIS,
                                                                                           "The incoming attachment with ID '" +
                                                                                                   aIncomingAttachment.getId () +
                                                                                                   "'",
                                                                                           AS4SizeLimitedInputStream.NO_LIMIT);
            return new AS4DecompressLimitInputStream (eCompressionMode.getDecompressStream (aCompressedIS),
                                                      aCompressedIS::getPosition,
                                                      nMaxDecompressedBytes,
                                                      nMaxCompressionRatio);
          }
          catch (final IOException ex)
          {
            // This is e.g. invoked, if the GZIP decompression failed because of
            // invalid payload
            throw new AS4DecompressException (ex);
          }
        }, aOldISP.isReadMultiple ()));

        // Remember the compression mode
        aIncomingAttachment.setCompressionMode (eCompressionMode);

        final String sAttachmentContentID = StringHelper.trimStart (aIncomingAttachment.getId (), "attachment=");
        // x.getHref() != null needed since, if a message contains a payload and
        // an attachment, it would throw a NullPointerException since a payload
        // does not have anything written in its partinfo therefore also now
        // href
        final Ebms3PartInfo aPartInfo = CollectionFind.findFirst (aUserMessage.getPayloadInfo ().getPartInfo (),
                                                                  x -> x.getHref () != null &&
                                                                       (x.getHref ().equals (sAttachmentContentID) ||
                                                                        x.getHref ()
                                                                         .equals (MessageHelperMethods.PREFIX_CID +
                                                                                  sAttachmentContentID)));
        if (aPartInfo != null && aPartInfo.getPartProperties () != null)
        {
          // Find "MimeType" property
          final Ebms3Property aProperty = CollectionFind.findFirst (aPartInfo.getPartProperties ().getProperty (),
                                                                    x -> x.getName ()
                                                                          .equalsIgnoreCase (MessageHelperMethods.PART_PROPERTY_MIME_TYPE));
          if (aProperty != null)
          {
            final String sMimeType = aProperty.getValue ();
            if (MimeTypeParser.safeParseMimeType (sMimeType) == null)
              LOGGER.warn ("Value '" +
                           LogEscapeHelper.getEscaped (sMimeType) +
                           "' of property '" +
                           MessageHelperMethods.PART_PROPERTY_MIME_TYPE +
                           "' is not a valid MIME type");
            aIncomingAttachment.overwriteMimeType (sMimeType);
          }
        }
      }
    }
  }

  @NonNull
    public static IAS4IncomingMessageState processIncomingEbmsMessage (@NonNull @WillNotClose final AS4ResourceHelper aResHelper,
                                                             @NonNull final Locale aLocale,
                                                             @NonNull final SoapHeaderElementProcessorRegistry aRegistry,
                                                             @NonNull final HttpHeaderMap aHttpHeaders,
                                                             @NonNull final Document aSoapDocument,
                                                             @NonNull final ESoapVersion eSoapVersion,
                                                             @NonNull final ICommonsList <WSS4JAttachment> aIncomingAttachments,
                                                             @NonNull final IAS4IncomingProfileSelector aAS4ProfileSelector,
                                                             @NonNull final AS4ErrorList aEbmsErrorMessagesTarget,
                                                             @NonNull final IAS4IncomingMessageMetadata aMessageMetadata) throws Phase4Exception
  {
    ValueEnforcer.notNull (aResHelper, "ResHelper");
    ValueEnforcer.notNull (aLocale, "Locale");
    ValueEnforcer.notNull (aHttpHeaders, "HttpHeaders");
    ValueEnforcer.notNull (aSoapDocument, "SoapDocument");
    ValueEnforcer.notNull (eSoapVersion, "SoapVersion");
    ValueEnforcer.notNull (aIncomingAttachments, "IncomingAttachments");
    ValueEnforcer.notNull (aAS4ProfileSelector, "AS4ProfileSelector");
    ValueEnforcer.notNull (aEbmsErrorMessagesTarget, "EbmsErrorMessagesTarget");
    ValueEnforcer.notNull (aMessageMetadata, "MessageMetadata");

    if (LOGGER.isDebugEnabled ())
    {
      LOGGER.debug ("Received the following SOAP " + eSoapVersion.getVersion () + " document:");
      LOGGER.debug (AS4XMLHelper.serializeXML (aSoapDocument));
      if (aIncomingAttachments.isEmpty ())
      {
        LOGGER.debug ("Without any incoming attachments");
      }
      else
      {
        LOGGER.debug ("Including the following " + aIncomingAttachments.size () + " attachments:");
        LOGGER.debug (LogEscapeHelper.getEscaped (aIncomingAttachments.toString ()));
      }
    }

    // This is where all data from the SOAP headers is stored to
    final AS4IncomingMessageState aIncomingState = new AS4IncomingMessageState (eSoapVersion, aResHelper, aLocale);
    aIncomingState.setMessageMode (aMessageMetadata.getMode ());

    // Handle all headers - modifies the state
    _processSoapHeaderElements (aRegistry,
                                aSoapDocument,
                                aIncomingAttachments,
                                aIncomingState,
                                aEbmsErrorMessagesTarget);

    // Here we know, if the message was signed and/or decrypted

    // The AS4 profile defines which message parts must be covered by the signature, so it must be
    // determined before the signature coverage check (see issue #392)
    final IAS4Profile aProfile;
    if (aEbmsErrorMessagesTarget.isEmpty ())
      aProfile = _determineAS4Profile (aAS4ProfileSelector, aIncomingState);
    else
      aProfile = null;

    // If the message was signed, make sure the signature really covers all
    // relevant message parts (see issues #318 and #392)
    if (aEbmsErrorMessagesTarget.isEmpty () && aIncomingState.isSoapSignatureChecked ())
      _checkSignatureCoverage (aSoapDocument, aIncomingAttachments, aIncomingState, aProfile, aEbmsErrorMessagesTarget);

    // Remember if header processing was successful or not
    final boolean bSoapHeaderElementProcessingSuccess = aEbmsErrorMessagesTarget.isEmpty ();
    aIncomingState.setSoapHeaderElementProcessingSuccessful (bSoapHeaderElementProcessingSuccess);

    // TODO add a callback functionality to access the raw - this should work for broken and valid
    // messages in parallel

    if (bSoapHeaderElementProcessingSuccess)
    {
      // Every message can only contain 1 User message or 1 pull message
      // aUserMessage can be null on incoming Pull-Message!
      final Ebms3UserMessage aEbmsUserMessage = aIncomingState.getEbmsUserMessage ();
      final Ebms3SignalMessage aEbmsSignalMessage = aIncomingState.getEbmsSignalMessage ();
      final Ebms3Error aEbmsError = aIncomingState.getEbmsError ();
      final Ebms3PullRequest aEbmsPullRequest = aIncomingState.getEbmsPullRequest ();
      final Ebms3Receipt aEbmsReceipt = aIncomingState.getEbmsReceipt ();

      // Check payload consistency
      final int nCountData = (aEbmsUserMessage != null ? 1 : 0) +
                             (aEbmsPullRequest != null ? 1 : 0) +
                             (aEbmsReceipt != null ? 1 : 0) +
                             (aEbmsError != null ? 1 : 0);
      if (nCountData != 1)
      {
        final String sDetails = "Expected a UserMessage(" +
                                (aEbmsUserMessage != null ? 1 : 0) +
                                "), a PullRequest(" +
                                (aEbmsPullRequest != null ? 1 : 0) +
                                "), a Receipt(" +
                                (aEbmsReceipt != null ? 1 : 0) +
                                ") or an Error(" +
                                (aEbmsError != null ? 1 : 0) +
                                ")";
        LOGGER.error (sDetails);

        // send EBMS:0001 error back
        aEbmsErrorMessagesTarget.add (EEbmsError.EBMS_VALUE_NOT_RECOGNIZED.errorBuilder (aLocale)
                                                                          .refToMessageInError (aIncomingState.getMessageID ())
                                                                          .errorDetail (sDetails)
                                                                          .build ());
      }

      final IPMode aPMode = aIncomingState.getPMode ();
      final PModeLeg aEffectiveLeg = aIncomingState.getEffectivePModeLeg ();

      // The AS4 profile was already determined above, for the signature coverage check.
      // Only do profile checks if a profile is set - that gets set when started with Server
      final IAS4ProfileValidator aValidator = aProfile == null ? null : aProfile.getValidator ();

      if (aEbmsUserMessage != null)
      {
        // User message requires PMode
        if (aPMode == null)
          throw new Phase4IncomingException ("No AS4 P-Mode configuration found for UserMessage!").setRetryFeasible (false);

        // Only check leg if the message is a usermessage
        if (aEffectiveLeg == null)
          throw new Phase4IncomingException ("No AS4 P-Mode leg could be determined!").setRetryFeasible (false);

        // Make sure the message was secured as the AS4 profile requires it. This cannot be disabled
        if (aProfile != null)
        {
          _checkSecurityAgainstProfile (aIncomingState, aProfile, aEbmsErrorMessagesTarget);
          if (aEbmsErrorMessagesTarget.isNotEmpty ())
            return aIncomingState;
        }

        // Make sure the message was secured as the PMode leg requires it (see issue #404)
        if (AS4Configuration.isIncomingSecurityEnforcePMode ())
        {
          _checkSecurityAgainstPModeLeg (aIncomingState, aEffectiveLeg, aEbmsErrorMessagesTarget);
          if (aEbmsErrorMessagesTarget.isNotEmpty ())
            return aIncomingState;
        }

        // Only do profile checks if a profile is set
        // Profile Checks gets set when started with Server
        if (aValidator != null)
        {
          if (aAS4ProfileSelector.validateAgainstProfile ())
          {
            final ErrorList aErrorList = new ErrorList ();
            aValidator.validatePMode (aPMode, aErrorList, EAS4ProfileValidationMode.USER_MESSAGE);
            aValidator.validateSoapMessage (aSoapDocument, aIncomingState.getSoapVersion (), aErrorList);
            aValidator.validateUserMessage (aEbmsUserMessage, aErrorList);
            aValidator.validateInitiatorIdentity (aEbmsUserMessage,
                                                  aIncomingState.getSigningCertificate (),
                                                  aMessageMetadata,
                                                  aErrorList);

            if (aErrorList.containsAtLeastOneError ())
            {
              LOGGER.error ("Error validating incoming AS4 UserMessage with the profile '" +
                            aProfile.getDisplayName () +
                            "'");

              for (final IError aError : aErrorList)
              {
                final String sDetails = aError.getAsString (aLocale);
                if (aError.isError ())
                {
                  LOGGER.error (LogEscapeHelper.getEscaped (sDetails));
                  aEbmsErrorMessagesTarget.add (EEbmsError.EBMS_PROCESSING_MODE_MISMATCH.errorBuilder (aLocale)
                                                                                        .refToMessageInError (aIncomingState.getMessageID ())
                                                                                        .errorDetail (sDetails,
                                                                                                      aError.getLinkedException ())
                                                                                        .build ());
                }
                else
                  LOGGER.warn (LogEscapeHelper.getEscaped (sDetails));
              }

              // Was previously a thrown exception - that's why we break heer
              return aIncomingState;
            }
          }
          else
          {
            LOGGER.warn ("The AS4 profile '" +
                         aProfile.getID () +
                         "' has a validation configured, but the usage was disabled using the IAS4IncomingProfileSelector");
          }
        }

        // Ensure the decrypted attachments are used
        final ICommonsList <WSS4JAttachment> aDecryptedAttachments = aIncomingState.hasDecryptedAttachments () ? aIncomingState.getDecryptedAttachments ()
                                                                                                               : aIncomingState.getOriginalAttachments ();

        // Decompress attachments (if compressed)
        // Result is directly in the decrypted attachments list!
        _decompressAttachments (aDecryptedAttachments, aEbmsUserMessage, aIncomingState);
      }
      else
        if (aEbmsSignalMessage != null)
        {
          // Signal message

          // Pull-request also requires PMode
          if (aEbmsPullRequest != null)
            if (aPMode == null)
              throw new Phase4IncomingException ("No AS4 P-Mode configuration found for PullRequest!");

          // Validator is only present if a Profile is present
          if (aValidator != null)
          {
            if (aAS4ProfileSelector.validateAgainstProfile ())
            {
              final ErrorList aErrorList = new ErrorList ();
              if (aPMode != null)
                aValidator.validatePMode (aPMode, aErrorList, EAS4ProfileValidationMode.SIGNAL_MESSAGE);
              aValidator.validateSignalMessage (aEbmsSignalMessage, aErrorList);

              if (aErrorList.containsAtLeastOneError ())
              {
                LOGGER.error ("Error validating incoming AS4 SignalMessage with the profile '" +
                              aProfile.getDisplayName () +
                              "'");

                for (final IError aError : aErrorList)
                {
                  final String sDetails = aError.getAsString (aLocale);
                  if (aError.isError ())
                  {
                    LOGGER.error (LogEscapeHelper.getEscaped (sDetails));
                    aEbmsErrorMessagesTarget.add (EEbmsError.EBMS_PROCESSING_MODE_MISMATCH.errorBuilder (aLocale)
                                                                                          .refToMessageInError (aIncomingState.getMessageID ())
                                                                                          .errorDetail (sDetails)
                                                                                          .build ());
                  }
                  else
                    LOGGER.warn (LogEscapeHelper.getEscaped (sDetails));
                }

                // Was previously a thrown exception - that's why we break here
                return aIncomingState;
              }
            }
            else
            {
              LOGGER.warn ("The AS4 profile '" +
                           aProfile.getID () +
                           "' has a validation configured, but the usage was disabled using the AS4ProfileSelector");
            }
          }
        }

      final boolean bUseDecryptedSoap = aIncomingState.hasDecryptedSoapDocument ();
      final Document aRealSoapDoc = bUseDecryptedSoap ? aIncomingState.getDecryptedSoapDocument () : aSoapDocument;
      assert aRealSoapDoc != null;

      // Find SOAP body (mandatory according to SOAP XSD)
      final Node aBodyNode = XMLHelper.getFirstChildElementOfName (aRealSoapDoc.getDocumentElement (),
                                                                   eSoapVersion.getNamespaceURI (),
                                                                   eSoapVersion.getBodyElementName ());
      if (aBodyNode == null)
        throw new Phase4IncomingException ((bUseDecryptedSoap ? "Decrypted" : "Original") +
                                           " SOAP document is missing a Body element").setRetryFeasible (false);

      aIncomingState.setSoapBodyPayloadNode (aBodyNode.getFirstChild ());

      final boolean bIsPingMessage = AS4Helper.isPingMessage (aPMode);
      aIncomingState.setPingMessage (bIsPingMessage);
    }

    return aIncomingState;
  }

  @Nullable
  private static IAS4IncomingMessageState _parseIncomingMessage (@NonNull final IAS4CryptoFactory aCryptoFactorySign,
                                                                 @NonNull final IAS4CryptoFactory aCryptoFactoryCrypt,
                                                                 @NonNull final IAS4PModeResolver aPModeResolver,
                                                                 @NonNull final IAS4IncomingAttachmentFactory aIAF,
                                                                 @NonNull final IAS4IncomingProfileSelector aAS4ProfileSelector,
                                                                 @NonNull @WillNotClose final AS4ResourceHelper aResHelper,
                                                                 @Nullable final IPMode aSendingPMode,
                                                                 @NonNull final Locale aLocale,
                                                                 @NonNull final IAS4IncomingMessageMetadata aIncomingMessageMetadata,
                                                                 @NonNull final HttpResponse aHttpResponse,
                                                                 final byte @NonNull [] aMessagePayload,
                                                                 @Nullable final IAS4IncomingDumper aIncomingDumper,
                                                                 @NonNull final IAS4IncomingSecurityConfiguration aIncomingSecurityConfiguration,
                                                                 @NonNull final IAS4IncomingReceiverConfiguration aIncomingReceiverConfiguration) throws Phase4Exception
  {
    // This wrapper will take the result
    final Wrapper <IAS4IncomingMessageState> aRetWrapper = new Wrapper <> ();

    // Handler for the parsed message
    final IAS4ParsedMessageCallback aCallback = (aHttpHeaders, aSoapDocument, eSoapVersion, aIncomingAttachments) -> {
      final AS4ErrorList aErrorMessages = new AS4ErrorList ();

      // Use the sending PMode as fallback, because from the incoming
      // receipt/error it is impossible to detect a PMode
      final SoapHeaderElementProcessorRegistry aRegistry = SoapHeaderElementProcessorRegistry.createDefault (aPModeResolver,
                                                                                                             aCryptoFactorySign,
                                                                                                             aCryptoFactoryCrypt,
                                                                                                             aSendingPMode,
                                                                                                             aIncomingSecurityConfiguration,
                                                                                                             aIncomingReceiverConfiguration);

      // Parse AS4, verify signature etc
      final IAS4IncomingMessageState aIncomingState = processIncomingEbmsMessage (aResHelper,
                                                                          aLocale,
                                                                          aRegistry,
                                                                          aHttpHeaders,
                                                                          aSoapDocument,
                                                                          eSoapVersion,
                                                                          aIncomingAttachments,
                                                                          aAS4ProfileSelector,
                                                                          aErrorMessages,
                                                                          aIncomingMessageMetadata);

      // TODO the error messages are not processed

      if (!aIncomingState.isSoapHeaderElementProcessingSuccessful ())
      {
        throw new Phase4IncomingException ("Error processing AS4 message", aIncomingState.getSoapWSS4JException ())
                                                                                                                   .setHttpStatusCode (CAS4Soap.HTTP_STATUS_CODE_MUST_UNDERSTAND)
                                                                                                                   .setRetryFeasible (false);
      }

      // Compared to the other processing, no SPI callbacks are invoked

      // Remember the parsed signal message
      aRetWrapper.set (aIncomingState);
    };

    // Create header map from response headers
    final HttpHeaderMap aHttpHeaders = new HttpHeaderMap ();
    for (final Header aHeader : aHttpResponse.getHeaders ())
      aHttpHeaders.addHeader (aHeader.getName (), aHeader.getValue ());

    try (final NonBlockingByteArrayInputStream aPayloadIS = new NonBlockingByteArrayInputStream (aMessagePayload))
    {
      // Parse incoming message
      parseAS4Message (aIAF,
                       aResHelper,
                       aIncomingMessageMetadata,
                       aPayloadIS,
                       aHttpHeaders,
                       aCallback,
                       aIncomingDumper);
    }
    catch (final Phase4Exception ex)
    {
      throw ex;
    }
    catch (final Exception ex)
    {
      // Wrap in Phase4Exception
      throw new Phase4IncomingException ("Error parsing AS4 message", ex).setHttpStatusCode (CAS4Soap.HTTP_STATUS_CODE_SENDER);
    }

    // This one contains the result
    return aRetWrapper.get ();
  }

  // Parse an AS4 SignalMessage
  @Nullable
    public static Ebms3SignalMessage parseIncomingSignalMessage (@NonNull final IAS4CryptoFactory aCryptoFactorySign,
                                                       @NonNull final IAS4CryptoFactory aCryptoFactoryCrypt,
                                                       @NonNull final IAS4PModeResolver aPModeResolver,
                                                       @NonNull final IAS4IncomingAttachmentFactory aIAF,
                                                       @NonNull final IAS4IncomingProfileSelector aAS4ProfileSelector,
                                                       @NonNull @WillNotClose final AS4ResourceHelper aResHelper,
                                                       @Nullable final IPMode aSendingPMode,
                                                       @NonNull final Locale aLocale,
                                                       @NonNull final IAS4IncomingMessageMetadata aIncomingMessageMetadata,
                                                       @NonNull final HttpResponse aHttpResponse,
                                                       final byte @NonNull [] aMessagePayload,
                                                       @Nullable final IAS4IncomingDumper aIncomingDumper,
                                                       @NonNull final IAS4IncomingSecurityConfiguration aIncomingSecurityConfiguration,
                                                       @NonNull final IAS4IncomingReceiverConfiguration aIncomingReceiverConfiguration,
                                                       @Nullable final IAS4IncomingSignalMessageConsumer aSignalMsgConsumer) throws Phase4Exception
  {
    final IAS4IncomingMessageState aIncomingState = _parseIncomingMessage (aCryptoFactorySign,
                                                                           aCryptoFactoryCrypt,
                                                                           aPModeResolver,
                                                                           aIAF,
                                                                           aAS4ProfileSelector,
                                                                           aResHelper,
                                                                           aSendingPMode,
                                                                           aLocale,
                                                                           aIncomingMessageMetadata,
                                                                           aHttpResponse,
                                                                           aMessagePayload,
                                                                           aIncomingDumper,
                                                                           aIncomingSecurityConfiguration,
                                                                           aIncomingReceiverConfiguration);
    if (aIncomingState == null)
    {
      // Error message was already logged
      return null;
    }

    final Ebms3SignalMessage ret = aIncomingState.getEbmsSignalMessage ();
    if (ret == null)
    {
      if (aIncomingState.getEbmsUserMessage () != null)
        LOGGER.warn ("A Message state is present, but it contains a UserMessage instead of a SignalMessage.");
      else
        LOGGER.warn ("A Message state is present, but it contains neither a UserMessage nor a SignalMessage.");
    }
    else
    {
      // Invoke consumer here, because we have the state
      if (aSignalMsgConsumer != null)
        aSignalMsgConsumer.handleSignalMessage (ret, aIncomingMessageMetadata, aIncomingState);
    }
    return ret;
  }

  // Parse an AS4 UserMessage
  @Nullable
    public static Ebms3UserMessage parseIncomingUserMessage (@NonNull final IAS4CryptoFactory aCryptoFactorySign,
                                                   @NonNull final IAS4CryptoFactory aCryptoFactoryCrypt,
                                                   @NonNull final IAS4PModeResolver aPModeResolver,
                                                   @NonNull final IAS4IncomingAttachmentFactory aIAF,
                                                   @NonNull final IAS4IncomingProfileSelector aAS4ProfileSelector,
                                                   @NonNull @WillNotClose final AS4ResourceHelper aResHelper,
                                                   @Nullable final IPMode aSendingPMode,
                                                   @NonNull final Locale aLocale,
                                                   @NonNull final IAS4IncomingMessageMetadata aIncomingMessageMetadata,
                                                   @NonNull final HttpResponse aHttpResponse,
                                                   final byte @NonNull [] aMessagePayload,
                                                   @Nullable final IAS4IncomingDumper aIncomingDumper,
                                                   @NonNull final IAS4IncomingSecurityConfiguration aIncomingSecurityConfiguration,
                                                   @NonNull final IAS4IncomingReceiverConfiguration aIncomingReceiverConfiguration,
                                                   @Nullable final IAS4IncomingUserMessageConsumer aUserMsgConsumer) throws Phase4Exception
  {
    final IAS4IncomingMessageState aIncomingState = _parseIncomingMessage (aCryptoFactorySign,
                                                                           aCryptoFactoryCrypt,
                                                                           aPModeResolver,
                                                                           aIAF,
                                                                           aAS4ProfileSelector,
                                                                           aResHelper,
                                                                           aSendingPMode,
                                                                           aLocale,
                                                                           aIncomingMessageMetadata,
                                                                           aHttpResponse,
                                                                           aMessagePayload,
                                                                           aIncomingDumper,
                                                                           aIncomingSecurityConfiguration,
                                                                           aIncomingReceiverConfiguration);
    if (aIncomingState == null)
    {
      // Error message was already logged
      return null;
    }

    final Ebms3UserMessage ret = aIncomingState.getEbmsUserMessage ();
    if (ret == null)
    {
      if (aIncomingState.getEbmsSignalMessage () != null)
        LOGGER.warn ("A Message state is present, but it contains a SignalMessage instead of a UserMessage.");
      else
        LOGGER.warn ("A Message state is present, but it contains neither a SignalMessage nor a UserMessage.");
    }
    else
    {
      // Invoke consumer here, because we have the state
      if (aUserMsgConsumer != null)
        aUserMsgConsumer.handleUserMessage (ret, aIncomingMessageMetadata, aIncomingState);
    }
    return ret;
  }

  // Parse as an AS4 UserMessage or an AS4 SignalMessage
  @NonNull
    public static ESuccess parseIncomingUserOrSignalMessage (@NonNull final IAS4CryptoFactory aCryptoFactorySign,
                                                   @NonNull final IAS4CryptoFactory aCryptoFactoryCrypt,
                                                   @NonNull final IAS4PModeResolver aPModeResolver,
                                                   @NonNull final IAS4IncomingAttachmentFactory aIAF,
                                                   @NonNull final IAS4IncomingProfileSelector aAS4ProfileSelector,
                                                   @NonNull @WillNotClose final AS4ResourceHelper aResHelper,
                                                   @Nullable final IPMode aSendingPMode,
                                                   @NonNull final Locale aLocale,
                                                   @NonNull final IAS4IncomingMessageMetadata aIncomingMessageMetadata,
                                                   @NonNull final HttpResponse aHttpResponse,
                                                   final byte @NonNull [] aMessagePayload,
                                                   @Nullable final IAS4IncomingDumper aIncomingDumper,
                                                   @NonNull final IAS4IncomingSecurityConfiguration aIncomingSecurityConfiguration,
                                                   @NonNull final IAS4IncomingReceiverConfiguration aIncomingReceiverConfiguration,
                                                   @Nullable final IAS4IncomingUserMessageConsumer aUserMsgConsumer,
                                                   @Nullable final IAS4IncomingSignalMessageConsumer aSignalMsgConsumer) throws Phase4Exception
  {
    final IAS4IncomingMessageState aIncomingState = _parseIncomingMessage (aCryptoFactorySign,
                                                                           aCryptoFactoryCrypt,
                                                                           aPModeResolver,
                                                                           aIAF,
                                                                           aAS4ProfileSelector,
                                                                           aResHelper,
                                                                           aSendingPMode,
                                                                           aLocale,
                                                                           aIncomingMessageMetadata,
                                                                           aHttpResponse,
                                                                           aMessagePayload,
                                                                           aIncomingDumper,
                                                                           aIncomingSecurityConfiguration,
                                                                           aIncomingReceiverConfiguration);
    if (aIncomingState == null)
    {
      // Error message was already logged
      return ESuccess.FAILURE;
    }

    final Ebms3UserMessage aUserMsg = aIncomingState.getEbmsUserMessage ();
    if (aUserMsg != null)
    {
      // Invoke consumer here, because we have the state
      if (aUserMsgConsumer != null)
        aUserMsgConsumer.handleUserMessage (aUserMsg, aIncomingMessageMetadata, aIncomingState);
    }
    else
    {
      final Ebms3SignalMessage aSignalMsg = aIncomingState.getEbmsSignalMessage ();
      if (aSignalMsg != null)
      {
        // Invoke consumer here, because we have the state
        if (aSignalMsgConsumer != null)
          aSignalMsgConsumer.handleSignalMessage (aSignalMsg, aIncomingMessageMetadata, aIncomingState);
      }
      else
        LOGGER.warn ("A Message state is present, but it contains neither a SignalMessage nor a UserMessage.");
    }
    return ESuccess.SUCCESS;
  }
}
