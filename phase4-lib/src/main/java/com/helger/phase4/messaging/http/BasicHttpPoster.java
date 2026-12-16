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
package com.helger.phase4.messaging.http;

import java.io.IOException;
import java.io.OutputStream;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.function.Consumer;

import org.apache.hc.client5.http.classic.methods.HttpPost;
import org.apache.hc.client5.http.protocol.HttpClientContext;
import org.apache.hc.core5.http.Header;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.HttpHeaders;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.HttpEntityWrapper;
import org.apache.hc.core5.http.message.StatusLine;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import com.helger.annotation.Nonempty;
import com.helger.annotation.Nonnegative;
import com.helger.annotation.WillNotClose;
import com.helger.base.concurrent.ThreadHelper;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.io.stream.StreamHelper;
import com.helger.base.log.LogEscapeHelper;
import com.helger.base.rt.StackTraceHelper;
import com.helger.base.timing.StopWatch;
import com.helger.base.tostring.ToStringGenerator;
import com.helger.base.wrapper.Wrapper;
import com.helger.http.CHttp;
import com.helger.http.CHttpHeader;
import com.helger.http.header.HttpHeaderMap;
import com.helger.httpclient.HttpClientFactory;
import com.helger.httpclient.HttpClientManager;
import com.helger.httpclient.HttpClientSettings;
import com.helger.httpclient.IHttpClientProvider;
import com.helger.httpclient.response.ExtendedHttpResponseException;
import com.helger.phase4.client.IAS4OnRetryCallback;
import com.helger.phase4.dump.AS4DumpManager;
import com.helger.phase4.dump.IAS4OutgoingDumper;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.messaging.EAS4MessageMode;
import com.helger.phase4.telemetry.CPhase4Telemetry;
import com.helger.phase4.telemetry.Phase4Metrics;
import com.helger.phase4.util.MultiOutputStream;
import com.helger.telemetry.ETelemetrySpanKind;
import com.helger.telemetry.ITelemetrySpan;
import com.helger.telemetry.Telemetry;
import com.helger.telemetry.TelemetryAttributes;

/**
 * A generic HTTP POST wrapper based on {@link IHttpClientProvider} and {@link HttpPost}. Since
 * 0.13.0 this is a standalone class which is injected as a member into the respective AS4 clients.
 *
 * @author Philip Helger
 */
public class BasicHttpPoster implements IHttpPoster
{
  /**
   * @return The default {@link HttpClientFactory} to be used. Never <code>null</code>. Since 4.9.0
   *         all automatic retries of Apache HttpClient are disabled, because retries are handled on
   *         the phase4-level.
   * @since 0.8.3
   */
  @NonNull
  public static HttpClientFactory createDefaultHttpClientFactory ()
  {
    return new HttpClientFactory (new HttpClientSettings ().setDisableAutomaticRetries (true));
  }

  /**
   * The default value for quoting HTTP header values.
   *
   * @deprecated Quoting breaks the multipart <code>Content-Type</code> header of MIME messages and
   *             is not supported by all receivers. Header values are never quoted in the next major
   *             version.
   */
  @Deprecated (forRemoval = true, since = "5.0.0")
  public static final boolean DEFAULT_QUOTE_HTTP_HEADERS = false;
  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (BasicHttpPoster.class);

  // By default no special SSL context present
  private HttpClientFactory m_aHttpClientFactory = createDefaultHttpClientFactory ();
  private HttpClientManager m_aSharedHttpClientManager;
  private Consumer <? super HttpPost> m_aHttpCustomizer;
  private boolean m_bQuoteHttpHeaders = DEFAULT_QUOTE_HTTP_HEADERS;

  public BasicHttpPoster ()
  {}

  @NonNull
  public final HttpClientFactory getHttpClientFactory ()
  {
    return m_aHttpClientFactory;
  }

  @NonNull
  public final BasicHttpPoster setHttpClientFactory (@NonNull final HttpClientFactory aHttpClientFactory)
  {
    ValueEnforcer.notNull (aHttpClientFactory, "HttpClientFactory");
    m_aHttpClientFactory = aHttpClientFactory;
    return this;
  }

  /**
   * @return The shared HTTP client manager used for all requests, or <code>null</code> if every
   *         request should use a new manager. The returned manager is never closed by this class.
   * @since 4.6.0
   */
  @Nullable
  public final HttpClientManager getSharedHttpClientManager ()
  {
    return m_aSharedHttpClientManager;
  }

  /**
   * Set a shared HTTP client manager to reuse connections across requests. The caller owns the
   * manager and must close it after this poster is no longer used. A shared manager must not be
   * closed while requests are running. Pass <code>null</code> to restore the default behavior of
   * creating and closing a manager per request.<br>
   * Note: when a shared manager is set, it is used as-is and the {@link HttpClientFactory} set via
   * {@link #setHttpClientFactory(HttpClientFactory)} is ignored. The shared manager carries its own
   * configuration (SSL context, TLS certificate capturing, proxy, timeouts etc.), so all such
   * settings must be applied to the {@link HttpClientFactory} used to create the shared manager.
   *
   * @param aSharedHttpClientManager
   *        The shared HTTP client manager to use. May be <code>null</code>.
   * @return this for chaining
   * @since 4.6.0
   */
  @NonNull
  public final BasicHttpPoster setSharedHttpClientManager (@Nullable @WillNotClose final HttpClientManager aSharedHttpClientManager)
  {
    m_aSharedHttpClientManager = aSharedHttpClientManager;
    return this;
  }

  @Nullable
  public final Consumer <? super HttpPost> getHttpCustomizer ()
  {
    return m_aHttpCustomizer;
  }

  /**
   * Set an optional customizer that is invoked for every HTTP POST, after the custom HTTP headers
   * were applied. The only exception is the <code>Accept</code> header of the custom HTTP headers:
   * it is applied after the customizer and only if the customizer did not set an
   * <code>Accept</code> header itself.
   *
   * @param aHttpCustomizer
   *        The customizer to use. May be <code>null</code>.
   * @return this for chaining
   */
  @NonNull
  public final BasicHttpPoster setHttpCustomizer (@Nullable final Consumer <? super HttpPost> aHttpCustomizer)
  {
    m_aHttpCustomizer = aHttpCustomizer;
    return this;
  }

  @Deprecated (forRemoval = true, since = "5.0.0")
  public final boolean isQuoteHttpHeaders ()
  {
    return m_bQuoteHttpHeaders;
  }

  @Deprecated (forRemoval = true, since = "5.0.0")
  @NonNull
  public final BasicHttpPoster setQuoteHttpHeaders (final boolean bQuoteHttpHeaders)
  {
    m_bQuoteHttpHeaders = bQuoteHttpHeaders;
    return this;
  }

  @Nullable
  private static String _getServerAddressOrNull (@NonNull final String sURL)
  {
    try
    {
      return URI.create (sURL).getHost ();
    }
    catch (final IllegalArgumentException ex)
    {
      return null;
    }
  }

  private static void _recordHttpAttemptTelemetry (@NonNull final ITelemetrySpan aSpan,
                                                   @NonNull final String sURL,
                                                   @NonNull final HttpEntity aHttpEntity,
                                                   @NonNull final StopWatch aSW,
                                                   @Nullable final Exception aException)
  {
    // The server address is only used on the span, because of its cardinality
    aSpan.setAttribute (CPhase4Telemetry.ATTR_SERVER_ADDRESS, _getServerAddressOrNull (sURL));

    final TelemetryAttributes.Builder aAttrs = TelemetryAttributes.builder ();
    if (aException == null)
    {
      aSpan.setAttribute (CPhase4Telemetry.ATTR_OUTCOME, CPhase4Telemetry.OUTCOME_SUCCESS);
      aSpan.setStatusOk ();
      aAttrs.put (CPhase4Telemetry.ATTR_OUTCOME, CPhase4Telemetry.OUTCOME_SUCCESS);
    }
    else
    {
      final String sErrorType = aException.getClass ().getName ();
      aSpan.setAttribute (CPhase4Telemetry.ATTR_OUTCOME, CPhase4Telemetry.OUTCOME_ERROR);
      aSpan.setAttribute (CPhase4Telemetry.ATTR_ERROR_TYPE, sErrorType);
      aSpan.recordException (aException);
      aSpan.setStatusError (aException.getMessage ());
      aAttrs.put (CPhase4Telemetry.ATTR_OUTCOME, CPhase4Telemetry.OUTCOME_ERROR)
            .put (CPhase4Telemetry.ATTR_ERROR_TYPE, sErrorType);
      if (aException instanceof final ExtendedHttpResponseException aHttpEx)
      {
        final int nStatusCode = aHttpEx.getStatusLine ().getStatusCode ();
        aSpan.setAttribute (CPhase4Telemetry.ATTR_HTTP_RESPONSE_STATUS_CODE, nStatusCode);
        aAttrs.put (CPhase4Telemetry.ATTR_HTTP_RESPONSE_STATUS_CODE, nStatusCode);
      }
    }

    final TelemetryAttributes aBuiltAttrs = aAttrs.build ();
    Phase4Metrics.HTTP_ATTEMPTS.add (1, aBuiltAttrs);
    Phase4Metrics.HTTP_DURATION.record (Phase4Metrics.getSeconds (aSW), aBuiltAttrs);
    // The length is unknown for streamed entities
    final long nContentLength = aHttpEntity.getContentLength ();
    if (nContentLength >= 0)
      Phase4Metrics.HTTP_REQUEST_SIZE.record (nContentLength, aBuiltAttrs);
  }

  /**
   * Send an arbitrary HTTP POST message to the provided URL, using the contained HttpClientFactory
   * as well as the customizer. Additionally the AS4 HTTP debugging is invoked in here.<br>
   * This method does NOT retry
   *
   * @param <T>
   *        Response data type
   * @param sURL
   *        The URL to send to. May neither be <code>null</code> nor empty.
   * @param aCustomHttpHeaders
   *        An optional http header map that should be applied. May be <code>null</code>.
   * @param aHttpEntity
   *        The HTTP entity to be send. May not be <code>null</code>.
   * @param aResponseHandler
   *        The Http response handler that should be used to convert the HTTP response to a domain
   *        object.
   * @param aConnectionDetailsConsumer
   *        An optional consumer that is invoked with the details of the used connection after a
   *        successful request. May be <code>null</code>. The value passed in may be
   *        <code>null</code> if no connection details were captured.
   * @return The HTTP response. May be <code>null</code>.
   * @throws IOException
   *         In case of IO error
   * @since 4.5.1
   */
  @Nullable
  public <T> T sendGenericMessage (@NonNull @Nonempty final String sURL,
                                   @Nullable final HttpHeaderMap aCustomHttpHeaders,
                                   @NonNull final HttpEntity aHttpEntity,
                                   @NonNull final HttpClientResponseHandler <? extends T> aResponseHandler,
                                   @Nullable final Consumer <? super AS4ConnectionDetails> aConnectionDetailsConsumer) throws IOException
  {
    ValueEnforcer.notEmpty (sURL, "URL");
    ValueEnforcer.notNull (aHttpEntity, "HttpEntity");

    final StopWatch aSW = StopWatch.createdStarted ();
    LOGGER.info ("Starting to transmit AS4 Message to '" + sURL + "'");

    @SuppressWarnings ("resource")
    final ITelemetrySpan aSpan = Telemetry.startSpan (CPhase4Telemetry.SPAN_HTTP_SEND, ETelemetrySpanKind.CLIENT);
    IOException aCaughtException = null;
    RuntimeException aCaughtRuntimeException = null;
    try
    {
      if (m_aSharedHttpClientManager != null)
        return _sendGenericMessageWithClientManager (sURL,
                                                     aCustomHttpHeaders,
                                                     aHttpEntity,
                                                     aResponseHandler,
                                                     aConnectionDetailsConsumer,
                                                     m_aSharedHttpClientManager);

      try (final HttpClientManager aClientMgr = new HttpClientManager (m_aHttpClientFactory))
      {
        return _sendGenericMessageWithClientManager (sURL,
                                                     aCustomHttpHeaders,
                                                     aHttpEntity,
                                                     aResponseHandler,
                                                     aConnectionDetailsConsumer,
                                                     aClientMgr);
      }
    }
    catch (final IOException ex)
    {
      // Remember something went wrong
      aCaughtException = ex;
      throw ex;
    }
    catch (final RuntimeException ex)
    {
      // Remember something went wrong
      aCaughtRuntimeException = ex;
      throw ex;
    }
    finally
    {
      aSW.stop ();
      _recordHttpAttemptTelemetry (aSpan,
                                   sURL,
                                   aHttpEntity,
                                   aSW,
                                   aCaughtException != null ? aCaughtException : aCaughtRuntimeException);
      aSpan.close ();
      if (aCaughtException != null)
      {
        LOGGER.warn ("Failed to transmit AS4 Message to '" +
                     sURL +
                     "' after " +
                     aSW.getMillis () +
                     " ms. Technical details: " +
                     aCaughtException.getClass ().getName () +
                     " - " +
                     LogEscapeHelper.getEscaped (aCaughtException.getMessage ()));
      }
      else
        LOGGER.info ("Finished transmitting AS4 Message to '" + sURL + "' after " + aSW.getMillis () + " ms");
    }
  }

  @Nullable
  private <T> T _sendGenericMessageWithClientManager (@NonNull @Nonempty final String sURL,
                                                      @Nullable final HttpHeaderMap aCustomHttpHeaders,
                                                      @NonNull final HttpEntity aHttpEntity,
                                                      @NonNull final HttpClientResponseHandler <? extends T> aResponseHandler,
                                                      @Nullable final Consumer <? super AS4ConnectionDetails> aConnectionDetailsConsumer,
                                                      @NonNull final HttpClientManager aClientMgr) throws IOException
  {
    final HttpPost aPost = new HttpPost (sURL);

    if (aCustomHttpHeaders != null)
    {
      // Always unify line endings
      // By default quoting is disabled
      // The Accept header is applied after the customizer
      aCustomHttpHeaders.forEachSingleHeader ( (sName, sValue) -> {
        if (!sName.equalsIgnoreCase (CHttpHeader.ACCEPT))
          aPost.addHeader (sName, sValue);
      }, true, m_bQuoteHttpHeaders);
    }

    aPost.setEntity (aHttpEntity);

    // Invoke optional customizer
    if (m_aHttpCustomizer != null)
      m_aHttpCustomizer.accept (aPost);

    // Apply the Accept header of the custom headers only, if the customizer did not set one (#422)
    // Never quote it, because a quoted value is not a valid list of media ranges
    if (aCustomHttpHeaders != null && !aPost.containsHeader (CHttpHeader.ACCEPT))
      for (final String sValue : aCustomHttpHeaders.getAllHeaderValues (CHttpHeader.ACCEPT))
        aPost.addHeader (CHttpHeader.ACCEPT, HttpHeaderMap.getUnifiedValue (sValue, false));

    // Debug sending
    AS4HttpDebug.debug (() -> {
      final StringBuilder ret = new StringBuilder ("SEND-START to ").append (sURL).append ("\n");
      try
      {
        for (final Header aHeader : aPost.getHeaders ())
          ret.append (aHeader.getName ()).append (": ").append (aHeader.getValue ()).append (CHttp.EOL);
        ret.append (CHttp.EOL);
        if (aHttpEntity.isRepeatable ())
          ret.append (GenericAS4HttpResponseHandler.getEntityString (aHttpEntity, -1));
        else
          ret.append ("## The payload is marked as 'not repeatable' and is the therefore not printed in debugging");
      }
      catch (final Exception ex)
      {
        ret.append ("## Exception listing payload: " + ex.getClass ().getName () + " -- " + ex.getMessage ())
           .append (CHttp.EOL);
        ret.append ("## ").append (StackTraceHelper.getStackAsString (ex));
      }
      return ret.toString ();
    });

    // Execute main HTTP request
    final HttpClientContext aHttpClientContext = HttpClientContext.create ();
    final T ret = aClientMgr.execute (aPost, aHttpClientContext, aResponseHandler);

    // Surface the details of the used connection if requested
    if (aConnectionDetailsConsumer != null)
      aConnectionDetailsConsumer.accept (AS4ConnectionDetails.createFromHttpClientContext (aHttpClientContext));

    return ret;
  }

  @NonNull
  protected static HttpEntity createDumpingHttpEntity (@Nullable final IAS4OutgoingDumper aOutgoingDumper,
                                                       @NonNull final HttpEntity aSrcEntity,
                                                       @NonNull @Nonempty final String sMessageID,
                                                       @Nullable final HttpHeaderMap aCustomHttpHeaders,
                                                       @Nonnegative final int nTry,
                                                       @NonNull final Wrapper <OutputStream> aDumpOSHolder) throws IOException
  {
    if (aOutgoingDumper == null)
    {
      // No dumper
      return aSrcEntity;
    }

    // We don't have a message processing state
    final OutputStream aDumpOS = aOutgoingDumper.onBeginRequest (EAS4MessageMode.REQUEST,
                                                                 null,
                                                                 null,
                                                                 sMessageID,
                                                                 aCustomHttpHeaders,
                                                                 nTry);
    if (aDumpOS == null)
    {
      // No dumping needed
      return aSrcEntity;
    }

    // Otherwise multiple calls to writeTo and getContent would crash
    if (!aSrcEntity.isRepeatable ())
      throw new IllegalStateException ("If dumping of outgoing messages is enabled, a repeatable entity must be provided");

    // Remember the output stream used for dumping (to be able to close it
    // later)
    aDumpOSHolder.set (aDumpOS);

    if (LOGGER.isDebugEnabled ())
      LOGGER.debug ("Creating dumping entity for the current request");

    return new HttpEntityWrapper (aSrcEntity)
    {
      @Override
      public void writeTo (@NonNull @WillNotClose final OutputStream aHttpOS) throws IOException
      {
        // Write to multiple output streams
        final MultiOutputStream aMultiOS = new MultiOutputStream (aHttpOS, aDumpOS);
        // write to both streams
        super.writeTo (aMultiOS);
        // Flush both, but do not close both
        aMultiOS.flush ();
      }
    };
  }

  /**
   * Wrap the provided response handler, so that an HTTP response with a status code that may be
   * retried is turned into an {@link ExtendedHttpResponseException}. The original handler is
   * invoked first, so that e.g. a received SOAP Fault can veto the retry via {@link HttpRetryVeto}.
   * If the server asks to retry later than allowed, the response is handled as usual.
   */
  @NonNull
  private static <T> HttpClientResponseHandler <T> _createRetryStatusCheckingResponseHandler (@NonNull final HttpClientResponseHandler <? extends T> aResponseHandler,
                                                                                              @NonNull final HttpRetrySettings aRetrySettings,
                                                                                              final boolean bCheckStatusCode)
  {
    return aHttpResponse -> {
      HttpRetryVeto.clear ();
      try
      {
        final T ret = aResponseHandler.handleResponse (aHttpResponse);
        if (!bCheckStatusCode ||
            !HttpRetryClassifier.classifyStatusCode (aHttpResponse.getCode ())
                                .isRetryFeasible (aRetrySettings.isReplaySafe ()))
          return ret;

        if (HttpRetryVeto.isVetoed ())
        {
          LOGGER.info ("The response handler vetoed the retry of the HTTP response with status code " +
                       aHttpResponse.getCode () +
                       " - not retrying");
          return ret;
        }

        final Header aRetryAfterHeader = aHttpResponse.getFirstHeader (HttpHeaders.RETRY_AFTER);
        final Duration aRetryAfter = aRetryAfterHeader == null ? null : HttpRetryClassifier.getRetryAfterDuration (
                                                                                                                   aRetryAfterHeader.getValue (),
                                                                                                                   Instant.now ());
        if (aRetryAfter != null && aRetryAfter.compareTo (aRetrySettings.getMaxRetryAfter ()) > 0)
        {
          LOGGER.info ("The server asked to retry after " +
                       aRetryAfter.toMillis () +
                       " ms, which exceeds the maximum of " +
                       aRetrySettings.getMaxRetryAfter ().toMillis () +
                       " ms - not retrying");
          return ret;
        }

        // The response body was already consumed by the original handler
        throw new ExtendedHttpResponseException (new StatusLine (aHttpResponse),
                                                 aHttpResponse,
                                                 null,
                                                 StandardCharsets.ISO_8859_1);
      }
      finally
      {
        // Never leave a veto behind for a later request in the same thread
        HttpRetryVeto.clear ();
      }
    };
  }

  @NonNull
  private static String _getErrorText (@NonNull final String sMessageID,
                                       @NonNull final String sURL,
                                       @NonNull final IOException ex)
  {
    return "Error sending message '" +
           sMessageID +
           "' to '" +
           sURL +
           "': " +
           ex.getClass ().getSimpleName () +
           " - " +
           LogEscapeHelper.getEscaped (ex.getMessage ());
  }

  /**
   * Send an arbitrary HTTP POST message to the provided URL, using the contained HttpClientFactory
   * as well as the customizer. Additionally the AS4 HTTP debugging is invoked in here. Additionally
   * the details of the connection of the (last) successful HTTP exchange are surfaced to the
   * provided consumer.<br>
   * Since 4.9.0 only failures that are classified as retriable by {@link HttpRetryClassifier} are
   * retried. This includes HTTP responses with a retriable status code (e.g. 503), independent of
   * the configuration whether all HTTP status codes are accepted. On the last try such a response
   * is handled as usual.
   *
   * @param <T>
   *        Response data type
   * @param sURL
   *        The URL to send to. May neither be <code>null</code> nor empty.
   * @param aCustomHttpHeaders
   *        An optional http header map that should be applied. May be <code>null</code>.
   * @param aHttpEntity
   *        The HTTP entity to be send. May not be <code>null</code>.
   * @param sMessageID
   *        the AS4 message ID. May not be <code>null</code>.
   * @param aRetrySettings
   *        The retry settings to use. May not be <code>null</code>.
   * @param aResponseHandler
   *        The HTTP response handler that should be used to convert the HTTP response to a domain
   *        object.
   * @param aOutgoingDumper
   *        An optional outgoing dumper for this message. May be <code>null</code> to use the global
   *        one.
   * @param aRetryCallback
   *        An optional retry callback that is invoked, before a retry happens. May be
   *        <code>null</code>.
   * @param aConnectionDetailsConsumer
   *        An optional consumer that is invoked with the details of the used connection after each
   *        successful attempt. May be <code>null</code>. The value passed in may be
   *        <code>null</code> if no connection details were captured.
   * @return The HTTP response data as indicated by the ResponseHandler. Should not be
   *         <code>null</code> but basically depends on the response handler.
   * @throws IOException
   *         In case of IO error
   * @since 4.5.1
   */
  @Nullable
  public <T> T sendGenericMessageWithRetries (@NonNull final String sURL,
                                              @Nullable final HttpHeaderMap aCustomHttpHeaders,
                                              @NonNull final HttpEntity aHttpEntity,
                                              @NonNull final String sMessageID,
                                              @NonNull final HttpRetrySettings aRetrySettings,
                                              @NonNull final HttpClientResponseHandler <? extends T> aResponseHandler,
                                              @Nullable final IAS4OutgoingDumper aOutgoingDumper,
                                              @Nullable final IAS4OnRetryCallback aRetryCallback,
                                              @Nullable final Consumer <? super AS4ConnectionDetails> aConnectionDetailsConsumer) throws IOException
  {
    // Parameter or global one - may still be null
    final IAS4OutgoingDumper aRealOutgoingDumper = aOutgoingDumper != null ? aOutgoingDumper : AS4DumpManager
                                                                                                             .getOutgoingDumper ();

    // This class holds the effective OutputStream to which the dump is written
    final Wrapper <OutputStream> aDumpOSHolder = new Wrapper <> ();
    IOException aCaughtException = null;
    try
    {
      if (aRetrySettings.isRetryEnabled ())
      {
        // Send with retry
        if (!aHttpEntity.isRepeatable ())
          throw new IllegalStateException ("If retry is enabled, a repeatable entity must be provided");

        final int nMaxRetries = aRetrySettings.getMaxRetries ();
        final int nMaxTries = 1 + nMaxRetries;
        final boolean bReplaySafe = aRetrySettings.isReplaySafe ();
        final Duration aMaxDurationBeforeRetry = aRetrySettings.getMaxDurationBeforeRetry ();
        Duration aDurationBeforeRetry = aRetrySettings.getDurationBeforeRetry ();
        int nUnknownHostRetries = 0;
        for (int nTry = 0; nTry < nMaxTries; nTry++)
        {
          if (nTry > 0)
            LOGGER.info ("Retry #" + nTry + "/" + nMaxRetries + " for sending message with ID '" + sMessageID + "'");

          final boolean bLastTry = nTry == nMaxTries - 1;
          try
          {
            // Create a new one every time (for new filename, new timestamp,
            // etc.)
            final HttpEntity aDumpingEntity = createDumpingHttpEntity (aRealOutgoingDumper,
                                                                       aHttpEntity,
                                                                       sMessageID,
                                                                       aCustomHttpHeaders,
                                                                       nTry,
                                                                       aDumpOSHolder);

            // On the last try, a response with a retriable status code is handled as usual
            final HttpClientResponseHandler <? extends T> aRealResponseHandler = _createRetryStatusCheckingResponseHandler (aResponseHandler,
                                                                                                                            aRetrySettings,
                                                                                                                            !bLastTry);

            // Dump only for the first try - the remaining tries
            return sendGenericMessage (sURL,
                                       aCustomHttpHeaders,
                                       aDumpingEntity,
                                       aRealResponseHandler,
                                       aConnectionDetailsConsumer);
          }
          catch (final AS4HttpUnauthorizedException ex)
          {
            // HTTP 401 must never be retried
            LOGGER.warn ("Received HTTP 401 for message with ID '" + sMessageID + "' - stopping all retries");
            throw ex;
          }
          catch (final IOException ex)
          {
            // Last try? -> propagate exception
            if (bLastTry)
              throw ex;

            // Check if the error may be retried at all
            final EHttpRetryClassification eClassification = HttpRetryClassifier.classifyException (ex);
            if (!eClassification.isRetryFeasible (bReplaySafe))
            {
              LOGGER.warn (_getErrorText (sMessageID, sURL, ex));
              LOGGER.info ("The error is classified as " +
                           eClassification +
                           " (replay safe: " +
                           bReplaySafe +
                           ") - stopping all retries");
              throw ex;
            }

            // An unknown host is often a configuration error rather than a transient one
            if (ex instanceof UnknownHostException)
            {
              nUnknownHostRetries++;
              if (nUnknownHostRetries > aRetrySettings.getMaxRetriesUnknownHost ())
              {
                LOGGER.warn (_getErrorText (sMessageID, sURL, ex));
                LOGGER.info ("The maximum number of " +
                             aRetrySettings.getMaxRetriesUnknownHost () +
                             " retries for an unknown host was reached - stopping all retries");
                throw ex;
              }
            }

            // After the first retry, increase the waiting time, but not above the maximum (unless
            // the initial duration is already longer)
            if (nTry > 0)
            {
              final Duration aIncreased = HttpRetrySettings.getIncreased (aDurationBeforeRetry,
                                                                          aRetrySettings.getRetryIncreaseFactor ());
              final Duration aUpperLimit = aRetrySettings.getDurationBeforeRetry ()
                                                         .compareTo (aMaxDurationBeforeRetry) > 0 ? aRetrySettings
                                                                                                                  .getDurationBeforeRetry ()
                                                                                                  : aMaxDurationBeforeRetry;
              aDurationBeforeRetry = aIncreased.compareTo (aUpperLimit) > 0 ? aUpperLimit : aIncreased;
            }
            Duration aEffectiveDurationBeforeRetry = HttpRetrySettings.getWithJitter (aDurationBeforeRetry,
                                                                                      aRetrySettings.getJitterFactor ());

            // Honour the "Retry-After" response header, if present
            final Duration aRetryAfter = HttpRetryClassifier.getRetryAfterDuration (ex, Instant.now ());
            if (aRetryAfter != null)
            {
              if (aRetryAfter.compareTo (aRetrySettings.getMaxRetryAfter ()) > 0)
              {
                LOGGER.warn (_getErrorText (sMessageID, sURL, ex));
                LOGGER.info ("The server asked to retry after " +
                             aRetryAfter.toMillis () +
                             " ms, which exceeds the maximum of " +
                             aRetrySettings.getMaxRetryAfter ().toMillis () +
                             " ms - stopping all retries");
                throw ex;
              }
              if (aRetryAfter.compareTo (aEffectiveDurationBeforeRetry) > 0)
                aEffectiveDurationBeforeRetry = aRetryAfter;
            }

            if (aRetryCallback != null)
              if (aRetryCallback.onBeforeRetry (sMessageID,
                                                sURL,
                                                nTry,
                                                nMaxTries,
                                                aEffectiveDurationBeforeRetry.toMillis (),
                                                ex).isBreak ())
              {
                // Explicitly interrupt retry
                LOGGER.warn (_getErrorText (sMessageID, sURL, ex));
                LOGGER.info ("Retrying was explicitly stopped by the RetryCallback");

                // Propagate Exception as if it would be the last retry
                throw ex;
              }

            LOGGER.warn (_getErrorText (sMessageID, sURL, ex));
            LOGGER.info ("Now waiting " + aEffectiveDurationBeforeRetry.toMillis () + " ms, then retrying");
            Phase4Metrics.HTTP_RETRIES.add (1,
                                            TelemetryAttributes.builder ()
                                                               .put (CPhase4Telemetry.ATTR_HTTP_RETRY_CLASSIFICATION,
                                                                     eClassification.name ())
                                                               .build ());

            // Sleep and try again afterwards
            if (ThreadHelper.sleep (aEffectiveDurationBeforeRetry.toMillis ()).isFailure ())
            {
              // A real thread interrupt means "stop"
              LOGGER.warn ("Waiting before the retry was interrupted - stopping all retries");
              throw ex;
            }
          }
          finally
          {
            // Flush and close the dump output stream (if any)
            StreamHelper.close (aDumpOSHolder.get ());
          }
        }
        throw new IllegalStateException ("Should never be reached (after maximum of " + nMaxTries + " tries)!");
      }

      // else non retry
      {
        final HttpEntity aDumpingEntity = createDumpingHttpEntity (aRealOutgoingDumper,
                                                                   aHttpEntity,
                                                                   sMessageID,
                                                                   aCustomHttpHeaders,
                                                                   0,
                                                                   aDumpOSHolder);
        try
        {
          // Send without retry
          return sendGenericMessage (sURL,
                                     aCustomHttpHeaders,
                                     aDumpingEntity,
                                     aResponseHandler,
                                     aConnectionDetailsConsumer);
        }
        finally
        {
          // Close the dump output stream (if any)
          StreamHelper.close (aDumpOSHolder.get ());

          // A veto is irrelevant without retries
          HttpRetryVeto.clear ();
        }
      }
    }
    catch (final IOException ex)
    {
      aCaughtException = ex;
      throw ex;
    }
    finally
    {
      // Add the possibility to close open resources
      if (aRealOutgoingDumper != null && aDumpOSHolder.isSet ())
        try
        {
          aRealOutgoingDumper.onEndRequest (EAS4MessageMode.REQUEST, null, null, sMessageID, aCaughtException);
        }
        catch (final Exception ex)
        {
          LOGGER.error ("OutgoingDumper.onEndRequest failed. Dumper=" +
                        aRealOutgoingDumper +
                        "; MessageID=" +
                        sMessageID,
                        ex);
        }
    }
  }

  @Override
  public String toString ()
  {
    return new ToStringGenerator (this).append ("HttpClientFactory", m_aHttpClientFactory)
                                       .append ("HttpCustomizer", m_aHttpCustomizer)
                                       .append ("QuoteHttpHeaders", m_bQuoteHttpHeaders)
                                       .getToString ();
  }
}
