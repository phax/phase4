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

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.httpclient.HttpClientSettings;

/**
 * Base {@link HttpClientSettings} for AS4 connections. AS4 is stateless, so cookie management is
 * disabled by default. Otherwise a long living HTTP client would keep sending outdated cookies, that
 * some firewalls answer with unexpected responses (see
 * <a href="https://github.com/phax/phoss-ap/issues/160">phoss-ap#160</a>). It can be enabled again
 * via {@link #setCookieManagementEnabled(boolean)}.
 *
 * @author Philip Helger
 * @since 5.0.0
 */
@NotThreadSafe
public class Phase4HttpClientSettings extends HttpClientSettings
{
  public Phase4HttpClientSettings ()
  {
    // AS4 is stateless - see class Javadoc
    setCookieManagementEnabled (false);
  }
}
