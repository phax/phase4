/*
 * Copyright (C) 2020-2026 Philip Helger (www.helger.com)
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
package com.helger.phase4.dynamicdiscovery;

import java.io.IOException;

import org.jspecify.annotations.NonNull;

import com.helger.annotation.concurrent.Immutable;
import com.helger.http.CHttp;
import com.helger.phase4.messaging.http.HttpRetryClassifier;
import com.helger.smpclient.exception.SMPClientBadResponseException;
import com.helger.smpclient.exception.SMPClientException;
import com.helger.smpclient.exception.SMPClientHttpException;
import com.helger.smpclient.exception.SMPClientNotFoundException;
import com.helger.smpclient.exception.SMPClientSMPUnavailableException;

/**
 * Decide whether a failed SMP lookup may be retried at a later point in time. SMP queries are HTTP
 * GET requests, so replaying them is always safe. Also determine the {@link ESmpLookupErrorCode} of a
 * failed SMP lookup.
 *
 * @author Philip Helger
 * @since 4.9.0
 */
@Immutable
public final class SMPRetryClassifier
{
  private SMPRetryClassifier ()
  {}

  /**
   * Check if a retry is feasible for the provided SMP client exception.
   * <ul>
   * <li>The SMP could not be contacted at all (unknown host, connection refused, timeout) - retry is
   * feasible</li>
   * <li>The SMP responded with an HTTP error - decided by the HTTP status code (see
   * {@link HttpRetryClassifier#classifyStatusCode(int)}), so e.g. 503 is feasible, but 400, 403 and
   * 404 are not</li>
   * <li>The SMP response was invalid (e.g. invalid signature, malformed XML) - retry is not
   * feasible</li>
   * <li>Other errors are decided by their causing {@link IOException} (see
   * {@link HttpRetryClassifier#classifyException(IOException)}). Errors without such a cause (e.g.
   * identifier or certificate mismatch) are not feasible.</li>
   * </ul>
   *
   * @param ex
   *        The exception to check. May not be <code>null</code>.
   * @return <code>true</code> if a retry is feasible, <code>false</code> if not.
   */
  public static boolean isRetryFeasible (@NonNull final SMPClientException ex)
  {
    return switch (ex)
    {
      // The SMP could not be contacted at all
      case final SMPClientSMPUnavailableException aUnavailableEx -> true;
      // An HTTP response was received - decide on the status code
      case final SMPClientHttpException aHttpEx -> HttpRetryClassifier.classifyStatusCode (aHttpEx.getResponseStatusCode ())
                                                                       .isRetryFeasible (true);
      // Invalid signature, malformed or empty response, missing trust store
      case final SMPClientBadResponseException aBadResponseEx -> false;
      // Decide on the technical cause, if present. Otherwise e.g. identifier mismatch or
      // certificate mismatch
      default -> ex.getCause () instanceof final IOException aIOEx &&
                 HttpRetryClassifier.classifyException (aIOEx).isRetryFeasible (true);
    };
  }

  /**
   * Get the error code for the provided SMP client exception.
   * <ul>
   * <li>HTTP 404 - {@link ESmpLookupErrorCode#NO_SERVICE_METADATA}</li>
   * <li>The SMP could not be contacted at all, answered with an HTTP 5xx status code or with an
   * invalid response, or another {@link IOException} occurred -
   * {@link ESmpLookupErrorCode#SMP_UNAVAILABLE}</li>
   * <li>Everything else (e.g. other HTTP 4xx status codes, identifier or certificate mismatch) -
   * {@link ESmpLookupErrorCode#OTHER}</li>
   * </ul>
   *
   * @param ex
   *        The exception to check. May not be <code>null</code>.
   * @return The error code and never <code>null</code>.
   * @since 4.9.4
   */
  @NonNull
  public static ESmpLookupErrorCode getErrorCode (@NonNull final SMPClientException ex)
  {
    return switch (ex)
    {
      // The SMP answered that it has no such Service Metadata
      case final SMPClientNotFoundException aNotFoundEx -> ESmpLookupErrorCode.NO_SERVICE_METADATA;
      // The SMP could not be contacted at all
      case final SMPClientSMPUnavailableException aUnavailableEx -> ESmpLookupErrorCode.SMP_UNAVAILABLE;
      // An HTTP response was received - a 5xx is a problem of the SMP, a 4xx one of the request
      case final SMPClientHttpException aHttpEx -> aHttpEx.getResponseStatusCode () >= CHttp.HTTP_INTERNAL_SERVER_ERROR
                                                   ? ESmpLookupErrorCode.SMP_UNAVAILABLE
                                                   : ESmpLookupErrorCode.OTHER;
      // Invalid signature, malformed or empty response, missing trust store
      case final SMPClientBadResponseException aBadResponseEx -> ESmpLookupErrorCode.SMP_UNAVAILABLE;
      // Any other technical problem, otherwise e.g. identifier or certificate mismatch
      default -> ex.getCause () instanceof IOException ? ESmpLookupErrorCode.SMP_UNAVAILABLE : ESmpLookupErrorCode.OTHER;
    };
  }
}
