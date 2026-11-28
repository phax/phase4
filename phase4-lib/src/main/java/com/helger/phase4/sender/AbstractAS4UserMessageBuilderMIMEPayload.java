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
package com.helger.phase4.sender;

import java.io.IOException;
import java.security.cert.CertPathBuilderException;

import javax.net.ssl.SSLException;
import javax.net.ssl.SSLHandshakeException;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import com.helger.annotation.Nonnegative;
import com.helger.annotation.OverridingMethodsMustInvokeSuper;
import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.annotation.style.OverrideOnDemand;
import com.helger.phase4.attachment.AS4OutgoingAttachment;
import com.helger.phase4.attachment.WSS4JAttachment;
import com.helger.phase4.client.AS4ClientUserMessage;
import com.helger.phase4.incoming.AS4IncomingReceiverConfiguration;
import com.helger.phase4.incoming.IAS4IncomingReceiverConfiguration;
import com.helger.phase4.incoming.crypto.AS4IncomingSecurityConfiguration;
import com.helger.phase4.incoming.crypto.IAS4IncomingSecurityConfiguration;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.messaging.http.AS4HttpResponseTooLargeException;
import com.helger.phase4.messaging.http.AS4HttpUnauthorizedException;
import com.helger.phase4.util.AS4ResourceHelper;
import com.helger.phase4.util.Phase4Exception;

/**
 * Abstract builder base class for a user messages that puts also the main payload in a single MIME
 * part and NOT in the SOAP body.
 *
 * @author Philip Helger
 * @param <IMPLTYPE>
 *        The implementation type
 * @since 0.10.0
 */
@NotThreadSafe
public abstract class AbstractAS4UserMessageBuilderMIMEPayload <IMPLTYPE extends AbstractAS4UserMessageBuilderMIMEPayload <IMPLTYPE>>
                                                               extends
                                                               AbstractAS4UserMessageBuilder <IMPLTYPE>
{
  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (AbstractAS4UserMessageBuilderMIMEPayload.class);

  protected AS4OutgoingAttachment m_aPayload;

  /**
   * Create a new builder, with some fields already set as outlined in
   * {@link AbstractAS4UserMessageBuilder#AbstractAS4UserMessageBuilder()}
   */
  protected AbstractAS4UserMessageBuilderMIMEPayload ()
  {}

  /**
   * Get the payload to be send out.
   *
   * @return The currently set outgoing attachment payload. May be <code>null</code>.
   * @since 2.5.0
   */
  @Nullable
  public final AS4OutgoingAttachment payload ()
  {
    return m_aPayload;
  }

  /**
   * Set the payload to be send out. The payload is translated into the first attachment to the user
   * message.
   *
   * @param aBuilder
   *        The payload builder to be used. May be <code>null</code>.
   * @return this for chaining
   */
  @NonNull
  public final IMPLTYPE payload (final AS4OutgoingAttachment.@Nullable Builder aBuilder)
  {
    return payload (aBuilder == null ? null : aBuilder.build ());
  }

  /**
   * Set the payload to be send out.
   *
   * @param aPayload
   *        The payload to be used. May be <code>null</code>.
   * @return this for chaining
   */
  @NonNull
  public final IMPLTYPE payload (@Nullable final AS4OutgoingAttachment aPayload)
  {
    m_aPayload = aPayload;
    return thisAsT ();
  }

  @Override
  @OverridingMethodsMustInvokeSuper
  public boolean isEveryRequiredFieldSet ()
  {
    // No additional checks
    return super.isEveryRequiredFieldSet ();
  }

  /**
   * Create the main attachment. This is mainly intended for ENTSOG/BDEW to add some custom
   * properties.
   *
   * @param aPayload
   *        The outgoing main attachment as provided to the builder. Never <code>null</code>.s
   * @param aResHelper
   *        The resource helper to use for temporary files etc. Never <code>null</code>.
   * @return May be <code>null</code> to indicate not to use the main payload
   * @throws IOException
   *         in case of error
   * @since 2.2.2
   */
  @Nullable
  @OverrideOnDemand
  protected WSS4JAttachment createMainAttachment (@NonNull final AS4OutgoingAttachment aPayload,
                                                  @NonNull final AS4ResourceHelper aResHelper) throws IOException
  {
    return WSS4JAttachment.createOutgoingFileAttachment (aPayload, aResHelper);
  }

  /**
   * Create another attachment that is not "main". This is mainly intended for ENTSOG to add some
   * custom properties.
   *
   * @param aPayload
   *        The outgoing main attachment as provided to the builder. Never <code>null</code>.s
   * @param aResHelper
   *        The resource helper to use for temporary files etc. Never <code>null</code>.
   * @param nAttachmentIndex
   *        0-based attachment index. Always &ge; 0.
   * @return May be <code>null</code> to indicate not to use the payload
   * @throws IOException
   *         in case of error
   * @since 2.4.0
   */
  @Nullable
  @OverrideOnDemand
  protected WSS4JAttachment createOtherAttachment (@NonNull final AS4OutgoingAttachment aPayload,
                                                   @NonNull final AS4ResourceHelper aResHelper,
                                                   @Nonnegative final int nAttachmentIndex) throws IOException
  {
    return WSS4JAttachment.createOutgoingFileAttachment (aPayload, aResHelper);
  }

  @Nullable
  private static String _detectPeppolTlsHint (@NonNull final Throwable aRoot)
  {
    Throwable t = aRoot;
    while (t != null)
    {
      if (t instanceof SSLHandshakeException || t instanceof CertPathBuilderException)
      {
        return "TLS handshake failed (" +
               t.getClass ().getSimpleName () +
               ": " +
               t.getMessage () +
               "). The remote server certificate is not trusted by the configured truststore." +
               " See https://github.com/phax/phase4/wiki/Migrations for the 4.5.0 default change" +
               " and how to restore the previous behaviour (e.g." +
               " Phase4PeppolHttpClientSettings.setSSLContextTrustAll() for tests or" +
               " setSSLContextPeppolMozillaNSS() for production).";
      }
      if (t instanceof SSLException)
      {
        return "TLS error (" +
               t.getClass ().getSimpleName () +
               ": " +
               t.getMessage () +
               "). Check the SSLContext / truststore configured on the HttpClientSettings." +
               " See https://github.com/phax/phase4/wiki/Migrations for the 4.5.0 default change.";
      }
      final Throwable aCause = t.getCause ();
      if (aCause == t)
        break;
      t = aCause;
    }
    return null;
  }

  @Override
  protected final void mainSendMessage () throws Phase4Exception
  {
    // Temporary file manager
    try (final AS4ResourceHelper aResHelper = new AS4ResourceHelper ())
    {
      // Start building AS4 User Message
      final AS4ClientUserMessage aUserMsg = new AS4ClientUserMessage (aResHelper);
      applyToUserMessage (aUserMsg);

      if (m_aSendingDTConsumer != null)
      {
        try
        {
          // Eventually this call will determine the sendingDateTime if none is
          // set yet
          m_aSendingDTConsumer.onEffectiveSendingDateTime (aUserMsg.ensureSendingDateTime ().getSendingDateTime ());
        }
        catch (final Exception ex)
        {
          LOGGER.error ("Failed to invoke IAS4SendingDateTimeConsumer", ex);
        }
      }

      // No payload in SOAP - only one attachment
      aUserMsg.setPayload (null);

      // Add main attachment
      if (m_aPayload != null)
      {
        final WSS4JAttachment aMainAttachment = createMainAttachment (m_aPayload, aResHelper);
        if (aMainAttachment != null)
          aUserMsg.addAttachment (aMainAttachment);
      }

      // Add other attachments
      {
        int nIndex = 0;
        for (final AS4OutgoingAttachment aAttachment : m_aAttachments)
        {
          final WSS4JAttachment aOtherAttachment = createOtherAttachment (aAttachment, aResHelper, nIndex);
          if (aOtherAttachment != null)
            aUserMsg.addAttachment (aOtherAttachment);
          nIndex++;
        }
      }

      // Create on demand with all necessary parameters
      final IAS4IncomingSecurityConfiguration aIncomingSecurityConfiguration = new AS4IncomingSecurityConfiguration ().setSigningParams (m_aSigningParams.getClone ())
                                                                                                                      .setCryptParams (m_aCryptParams.getClone ())
                                                                                                                      .setDecryptParameterModifier (m_aDecryptParameterModifier);

      // Use defaults
      final IAS4IncomingReceiverConfiguration aIncomingReceiverConfiguration = new AS4IncomingReceiverConfiguration ();

      // Main sending
      AS4BidirectionalClientHelper.sendAS4UserMessageAndReceiveAS4SignalMessage (m_aCryptoFactorySign,
                                                                                 m_aCryptoFactoryCrypt,
                                                                                 pmodeResolver (),
                                                                                 incomingAttachmentFactory (),
                                                                                 incomingProfileSelector (),
                                                                                 aUserMsg,
                                                                                 m_aLocale,
                                                                                 m_sEndpointURL,
                                                                                 m_aBuildMessageCallback,
                                                                                 m_aOutgoingDumper,
                                                                                 m_aIncomingDumper,
                                                                                 aIncomingSecurityConfiguration,
                                                                                 aIncomingReceiverConfiguration,
                                                                                 m_aRetryCallback,
                                                                                 m_aResponseConsumer,
                                                                                 m_aSignalMsgConsumer,
                                                                                 m_aSignalMsgValidationResultHdl,
                                                                                 m_aSoapFaultConsumer);
    }
    catch (final Phase4Exception ex)
    {
      // Re-throw
      throw ex;
    }
    catch (final AS4HttpUnauthorizedException ex)
    {
      // HTTP 401 - a retry is not feasible
      throw new Phase4Exception ("The peer responded with HTTP 401", ex).setRetryFeasible (false);
    }
    catch (final AS4HttpResponseTooLargeException ex)
    {
      // The same response would be received again - a retry is not feasible
      throw new Phase4Exception ("The HTTP response of the peer is too large", ex).setRetryFeasible (false);
    }
    catch (final Exception ex)
    {
      // TODO If this is an ExtendedHttpResponseException then the incoming
      // dumper is never invoked

      // Specific version to say "Only for Peppol PMode" - as there is no consistent PMode ID, this
      // seems to be okay
      if (m_aPMode != null && "urn:fdc:peppol.eu:2017:agreements:tia:ap_provider".equals (m_aPMode.getAgreement ()))
      {
        // Detect TLS / PKIX failures so users hitting the 4.5.0 truststore
        // default change get a pointer at the migration wiki page
        final String sTlsHint = _detectPeppolTlsHint (ex);
        if (sTlsHint != null)
          throw new Phase4Exception (sTlsHint, ex);
      }

      // Wrap in phase4 Exception
      throw new Phase4Exception ("Wrapped Phase4Exception", ex);
    }
  }
}
