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
package com.helger.phase4;

import com.helger.annotation.concurrent.Immutable;
import com.helger.base.version.BuildVersionInfo;

/**
 * Contains application wide constants.
 *
 * @author Philip Helger
 */
@Immutable
public final class CAS4Version
{
  /** Current version - from properties file */
  public static final String BUILD_VERSION;
  /** Build timestamp - from properties file */
  public static final String BUILD_TIMESTAMP;

  static
  {
    final BuildVersionInfo aInfo = BuildVersionInfo.readFromClassPath (CAS4Version.class, "phase4-version.properties");
    BUILD_VERSION = aInfo.getVersion ();
    BUILD_TIMESTAMP = aInfo.getTimestamp ();
  }

  private CAS4Version ()
  {}
}
