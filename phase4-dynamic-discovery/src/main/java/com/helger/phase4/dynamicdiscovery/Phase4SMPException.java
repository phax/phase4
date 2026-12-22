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

import com.helger.base.enforce.ValueEnforcer;
import com.helger.phase4.util.Phase4Exception;
import com.helger.smpclient.exception.SMPClientException;

/**
 * SMP exception to be thrown from the endpoint detail providers. Use {@link #getErrorCode()} to
 * decide how to handle it - never the exception message.
 *
 * @author Philip Helger
 * @since 0.10.6
 */
public class Phase4SMPException extends Phase4Exception
{
  private final ESmpLookupErrorCode m_eErrorCode;

  /**
   * @param sMessage
   *        Error message
   * @deprecated Use {@link #Phase4SMPException(ESmpLookupErrorCode, String)} instead
   */
  @Deprecated (forRemoval = true, since = "4.9.4")
  public Phase4SMPException (@NonNull final String sMessage)
  {
    this (ESmpLookupErrorCode.OTHER, sMessage, null);
  }

  /**
   * @param sMessage
   *        Error message
   * @param aCause
   *        Optional causing exception
   * @deprecated Use {@link #Phase4SMPException(ESmpLookupErrorCode, String, SMPClientException)}
   *             instead
   */
  @Deprecated (forRemoval = true, since = "4.9.4")
  public Phase4SMPException (@NonNull final String sMessage, @Nullable final SMPClientException aCause)
  {
    this (ESmpLookupErrorCode.OTHER, sMessage, aCause);
  }

  /**
   * @param eErrorCode
   *        The error code. May not be <code>null</code>.
   * @param sMessage
   *        Error message
   * @since 4.9.4
   */
  public Phase4SMPException (@NonNull final ESmpLookupErrorCode eErrorCode, @NonNull final String sMessage)
  {
    this (eErrorCode, sMessage, null);
  }

  /**
   * @param eErrorCode
   *        The error code. May not be <code>null</code>.
   * @param sMessage
   *        Error message
   * @param aCause
   *        Optional causing exception
   * @since 4.9.4
   */
  public Phase4SMPException (@NonNull final ESmpLookupErrorCode eErrorCode,
                             @NonNull final String sMessage,
                             @Nullable final SMPClientException aCause)
  {
    super (sMessage, aCause);
    ValueEnforcer.notNull (eErrorCode, "ErrorCode");
    m_eErrorCode = eErrorCode;
  }

  /**
   * @return The error code of the failed SMP lookup. Never <code>null</code>.
   * @since 4.9.4
   */
  @NonNull
  public final ESmpLookupErrorCode getErrorCode ()
  {
    return m_eErrorCode;
  }

  /**
   * @return <code>true</code> if the SMP answered properly, but has no (matching) registration.
   * @see ESmpLookupErrorCode#isNegativeAnswer()
   * @since 4.9.4
   */
  public final boolean isNegativeAnswer ()
  {
    return m_eErrorCode.isNegativeAnswer ();
  }
}
