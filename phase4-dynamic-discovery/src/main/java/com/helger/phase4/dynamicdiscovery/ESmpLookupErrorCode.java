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

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.Nonempty;
import com.helger.base.id.IHasID;
import com.helger.base.lang.EnumHelper;

/**
 * The error code of a failed SMP lookup, as provided by {@link Phase4SMPException#getErrorCode()}.
 * Callers must decide on this error code and never on the exception message, because the message
 * is meant for humans and may change in any release.
 *
 * @author Philip Helger
 * @since 4.9.4
 */
public enum ESmpLookupErrorCode implements IHasID <String>
{
  /**
   * The SMP answered, but it has no Service Metadata for the participant and document type. This is
   * what an HTTP 404 of the SMP looks like. Note: the BDXR and BDXR2 endpoint detail providers cannot
   * tell this apart from {@link #NO_MATCHING_ENDPOINT} and always report the latter.
   */
  NO_SERVICE_METADATA ("no-service-metadata"),
  /**
   * The SMP answered with Service Metadata, but none of the contained endpoints matches the
   * requested process and transport profile.
   */
  NO_MATCHING_ENDPOINT ("no-matching-endpoint"),
  /**
   * The SMP could not be used: it could not be contacted (unknown host, connection refused,
   * timeout), it answered with an HTTP 5xx status code, its response was invalid (e.g. malformed XML
   * or invalid signature), or another I/O error occurred.
   */
  SMP_UNAVAILABLE ("smp-unavailable"),
  /**
   * Any other error, e.g. an HTTP 4xx status code other than 404, or an identifier or certificate
   * mismatch.
   */
  OTHER ("other");

  private final String m_sID;

  ESmpLookupErrorCode (@NonNull @Nonempty final String sID)
  {
    m_sID = sID;
  }

  @NonNull
  @Nonempty
  public String getID ()
  {
    return m_sID;
  }

  /**
   * @return <code>true</code> if the SMP answered properly, but has no (matching) registration
   *         - that is a valid answer of a healthy SMP and no failure of the SMP itself.
   */
  public boolean isNegativeAnswer ()
  {
    return this == NO_SERVICE_METADATA || this == NO_MATCHING_ENDPOINT;
  }

  @Nullable
  public static ESmpLookupErrorCode getFromIDOrNull (@Nullable final String sID)
  {
    return EnumHelper.getFromIDOrNull (ESmpLookupErrorCode.class, sID);
  }
}
