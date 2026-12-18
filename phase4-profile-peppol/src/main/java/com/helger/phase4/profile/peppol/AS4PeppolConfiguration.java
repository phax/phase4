/*
 * Copyright (C) 2019-2026 Philip Helger (www.helger.com)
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
package com.helger.phase4.profile.peppol;

import com.helger.annotation.concurrent.Immutable;
import com.helger.phase4.config.AS4Configuration;

/**
 * Peppol specific configuration properties of phase4. They are read from the same configuration as
 * {@link AS4Configuration#getConfig()}.
 *
 * @author Philip Helger
 * @since 5.0.0
 */
@Immutable
public final class AS4PeppolConfiguration
{
  /**
   * If <code>true</code>, incoming Peppol messages that violate the Peppol AS4 profile (e.g.
   * certificate references, message properties, PartyIds, Service and Action) are rejected with an
   * AS4 error. If <code>false</code>, the violation is only logged.
   */
  public static final String PROPERTY_PHASE4_PEPPOL_INBOUND_REJECT_ON_NON_COMPLIANCE = "phase4.peppol.inbound.reject-on-non-compliance";
  public static final boolean DEFAULT_PHASE4_PEPPOL_INBOUND_REJECT_ON_NON_COMPLIANCE = true;

  /**
   * If <code>true</code>, the PartyIds of incoming Peppol messages must match the Peppol seat ID
   * pattern. Set it to <code>false</code> for networks that use the Peppol rules with other PartyIds
   * (e.g. Nemhandel).
   */
  public static final String PROPERTY_PHASE4_PEPPOL_INBOUND_CHECK_SEAT_ID = "phase4.peppol.inbound.check-seat-id";
  public static final boolean DEFAULT_PHASE4_PEPPOL_INBOUND_CHECK_SEAT_ID = true;

  private AS4PeppolConfiguration ()
  {}

  /**
   * @return <code>true</code> if incoming Peppol messages that violate the Peppol AS4 profile are
   *         rejected, <code>false</code> if the violation is only logged. Defaults to
   *         {@value #DEFAULT_PHASE4_PEPPOL_INBOUND_REJECT_ON_NON_COMPLIANCE}.
   */
  public static boolean isInboundRejectOnNonCompliance ()
  {
    return AS4Configuration.getConfig ()
                           .getAsBoolean (PROPERTY_PHASE4_PEPPOL_INBOUND_REJECT_ON_NON_COMPLIANCE,
                                          DEFAULT_PHASE4_PEPPOL_INBOUND_REJECT_ON_NON_COMPLIANCE);
  }

  /**
   * @return <code>true</code> if the PartyIds of incoming Peppol messages must match the Peppol seat
   *         ID pattern, <code>false</code> if not. Defaults to
   *         {@value #DEFAULT_PHASE4_PEPPOL_INBOUND_CHECK_SEAT_ID}.
   */
  public static boolean isInboundCheckSeatID ()
  {
    return AS4Configuration.getConfig ()
                           .getAsBoolean (PROPERTY_PHASE4_PEPPOL_INBOUND_CHECK_SEAT_ID,
                                          DEFAULT_PHASE4_PEPPOL_INBOUND_CHECK_SEAT_ID);
  }
}
