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
package com.helger.phase4.crypto;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;

import java.security.KeyStore;

import org.apache.wss4j.common.crypto.Crypto;
import org.junit.Test;

/**
 * Test class for class {@link AS4CryptoFactoryInMemoryKeyStore}.
 *
 * @author Philip Helger
 */
public final class AS4CryptoFactoryInMemoryKeyStoreTest
{
  private static KeyStore _createEmptyKeyStore () throws Exception
  {
    final KeyStore ret = KeyStore.getInstance ("PKCS12");
    ret.load (null, null);
    return ret;
  }

  @Test
  public void testCACertsPassword () throws Exception
  {
    // With a trust store, so that the cacerts are not loaded
    final AS4CryptoFactoryInMemoryKeyStore aCF = new AS4CryptoFactoryInMemoryKeyStore (_createEmptyKeyStore (),
                                                                                       "alias",
                                                                                       "pw".toCharArray (),
                                                                                       _createEmptyKeyStore ());
    assertEquals (AS4CryptoFactoryInMemoryKeyStore.DEFAULT_CACERTS_PASSWORD, aCF.getCACertsPassword ());

    // The lazily created instance is reused
    final Crypto aCrypto1 = aCF.getCrypto (ECryptoMode.ENCRYPT_SIGN);
    assertNotNull (aCrypto1);
    assertSame (aCrypto1, aCF.getCrypto (ECryptoMode.DECRYPT_VERIFY));

    // Changing the password discards the existing instance
    assertSame (aCF, aCF.setCACertsPassword ("secret"));
    assertEquals ("secret", aCF.getCACertsPassword ());
    final Crypto aCrypto2 = aCF.getCrypto (ECryptoMode.ENCRYPT_SIGN);
    assertNotNull (aCrypto2);
    assertNotSame (aCrypto1, aCrypto2);
    assertSame (aCrypto2, aCF.getCrypto (ECryptoMode.ENCRYPT_SIGN));
  }
}
