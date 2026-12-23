/*
 * Copyright (C) 2015-2026 Pavel Rotek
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
package com.helger.phase4.entsog;

import org.apache.hc.core5.util.Timeout;

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.base.CGlobal;
import com.helger.http.tls.ETLSVersion;
import com.helger.http.tls.TLSConfigurationMode;
import com.helger.phase4.CAS4;
import com.helger.phase4.CAS4Version;
import com.helger.phase4.messaging.http.Phase4HttpClientSettings;

/**
 * Special {@link Phase4HttpClientSettings} with better defaults for ENTSOG.
 *
 * @author Pavel Rotek
 * @since 0.14.0
 */
@NotThreadSafe
public class Phase4ENTSOGHttpClientSettings extends Phase4HttpClientSettings
{
  public static final Timeout DEFAULT_ENTSOG_CONNECTION_REQUEST_TIMEOUT = Timeout.ofSeconds (1);
  public static final Timeout DEFAULT_ENTSOG_CONNECT_TIMEOUT = Timeout.ofSeconds (5);
  public static final Timeout DEFAULT_ENTSOG_RESPONSE_TIMEOUT = Timeout.ofSeconds (100);

  public Phase4ENTSOGHttpClientSettings ()
  {
    // ENTSOG 4.0 recommends TLS 1.3, minimum TLS 1.2
    setTLSConfigurationMode (new TLSConfigurationMode (new ETLSVersion [] { ETLSVersion.TLS_13, ETLSVersion.TLS_12 },
                                                       CGlobal.EMPTY_STRING_ARRAY));

    setConnectionRequestTimeout (DEFAULT_ENTSOG_CONNECTION_REQUEST_TIMEOUT);
    setConnectTimeout (DEFAULT_ENTSOG_CONNECT_TIMEOUT);
    setResponseTimeout (DEFAULT_ENTSOG_RESPONSE_TIMEOUT);

    // Set an explicit user agent
    setUserAgent (CAS4.LIB_NAME + "/" + CAS4Version.BUILD_VERSION + " " + CAS4.LIB_URL);

    // Explicitly disable retry here - done on the phase4-level
    setDisableAutomaticRetries (true);
  }
}
