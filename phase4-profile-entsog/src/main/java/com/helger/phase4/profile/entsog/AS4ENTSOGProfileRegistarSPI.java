/*
 * Copyright (C) 2015-2021 Pavel Rotek
 * pavel[dot]rotek[at]gmail[dot]com
 *
 * Copyright (C) 2021-2026 Philip Helger (www.helger.com)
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
package com.helger.phase4.profile.entsog;

import org.jspecify.annotations.NonNull;
import org.slf4j.Logger;

import com.helger.annotation.concurrent.Immutable;
import com.helger.annotation.style.IsSPIImplementation;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.model.pmode.IPModeIDProvider;
import com.helger.phase4.profile.AS4Profile;
import com.helger.phase4.profile.EAS4ProfileSecurityRequirement;
import com.helger.phase4.profile.IAS4ProfilePModeProvider;
import com.helger.phase4.profile.IAS4ProfileRegistrar;
import com.helger.phase4.profile.IAS4ProfileRegistrarSPI;

/**
 * Library specific implementation of {@link IAS4ProfileRegistrarSPI}.
 *
 * @author Pavel Rotek
 */
@Immutable
@IsSPIImplementation
public final class AS4ENTSOGProfileRegistarSPI implements IAS4ProfileRegistrarSPI
{
  /** Profile ID for ENTSOG v3.6 (RSA-based) */
  public static final String AS4_PROFILE_ID = "entsog";
  public static final String AS4_PROFILE_NAME = "ENTSOG";

  /** Profile ID for ENTSOG v4.0 EdDSA/X25519 (primary profile) */
  public static final String AS4_PROFILE_ID_V4_EDDSA = "entsog4-eddsa";
  public static final String AS4_PROFILE_NAME_V4_EDDSA = "ENTSOG 4.0 EdDSA";

  /** Profile ID for ENTSOG v4.0 ECDSA/ECDH-ES (alternative profile) */
  public static final String AS4_PROFILE_ID_V4_ECDSA = "entsog4-ecdsa";
  public static final String AS4_PROFILE_NAME_V4_ECDSA = "ENTSOG 4.0 ECDSA";

  public static final IPModeIDProvider PMODE_ID_PROVIDER = IPModeIDProvider.DEFAULT_DYNAMIC;

  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (AS4ENTSOGProfileRegistarSPI.class);

  public void registerAS4Profile (@NonNull final IAS4ProfileRegistrar aRegistrar)
  {
    // ENTSOG v3.6 (legacy, RSA-based)
    final IAS4ProfilePModeProvider aDefaultPModeProvider = (i, r, a) -> ENTSOGPMode.createENTSOGPMode (i,
                                                                                                       r,
                                                                                                       a,
                                                                                                       PMODE_ID_PROVIDER,
                                                                                                       true);

    if (LOGGER.isDebugEnabled ())
      LOGGER.debug ("Registering phase4 profile '" + AS4_PROFILE_ID + "'");
    aRegistrar.registerProfile (new AS4Profile (AS4_PROFILE_ID,
                                                AS4_PROFILE_NAME,
                                                ENTSOGCompatibilityValidator::new,
                                                aDefaultPModeProvider,
                                                PMODE_ID_PROVIDER,
                                                false,
                                                false,
                                                EAS4ProfileSecurityRequirement.UNSPECIFIED,
                                                EAS4ProfileSecurityRequirement.UNSPECIFIED));

    // ENTSOG v4.0 EdDSA/X25519 (primary profile)
    final IAS4ProfilePModeProvider aEdDSAPModeProvider = (i, r, a) -> ENTSOG4PMode.createENTSOG4PMode (i,
                                                                                                       r,
                                                                                                       a,
                                                                                                       PMODE_ID_PROVIDER,
                                                                                                       true,
                                                                                                       ENTSOG4PMode.generatePModeLegSecurityEdDSA ());

    if (LOGGER.isDebugEnabled ())
      LOGGER.debug ("Registering phase4 profile '" + AS4_PROFILE_ID_V4_EDDSA + "'");
    aRegistrar.registerProfile (new AS4Profile (AS4_PROFILE_ID_V4_EDDSA,
                                                AS4_PROFILE_NAME_V4_EDDSA,
                                                () -> new ENTSOG4CompatibilityValidator ().setAllowECDSA (false),
                                                aEdDSAPModeProvider,
                                                PMODE_ID_PROVIDER,
                                                false,
                                                false,
                                                EAS4ProfileSecurityRequirement.UNSPECIFIED,
                                                EAS4ProfileSecurityRequirement.UNSPECIFIED));

    // ENTSOG v4.0 ECDSA/ECDH-ES (alternative profile)
    final IAS4ProfilePModeProvider aECDSAPModeProvider = (i, r, a) -> ENTSOG4PMode.createENTSOG4PMode (i,
                                                                                                       r,
                                                                                                       a,
                                                                                                       PMODE_ID_PROVIDER,
                                                                                                       true,
                                                                                                       ENTSOG4PMode.generatePModeLegSecurityECDSA ());

    if (LOGGER.isDebugEnabled ())
      LOGGER.debug ("Registering phase4 profile '" + AS4_PROFILE_ID_V4_ECDSA + "'");
    aRegistrar.registerProfile (new AS4Profile (AS4_PROFILE_ID_V4_ECDSA,
                                                AS4_PROFILE_NAME_V4_ECDSA,
                                                () -> new ENTSOG4CompatibilityValidator ().setAllowECDSA (true),
                                                aECDSAPModeProvider,
                                                PMODE_ID_PROVIDER,
                                                false,
                                                false,
                                                EAS4ProfileSecurityRequirement.UNSPECIFIED,
                                                EAS4ProfileSecurityRequirement.UNSPECIFIED));
  }
}
