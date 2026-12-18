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

import java.security.KeyStore;

import org.apache.wss4j.common.crypto.Crypto;
import org.apache.wss4j.common.crypto.Merlin;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.Nonempty;
import com.helger.annotation.concurrent.GuardedBy;
import com.helger.annotation.concurrent.ThreadSafe;
import com.helger.base.concurrent.SimpleReadWriteLock;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.tostring.ToStringGenerator;
import com.helger.security.keystore.IKeyStoreAndKeyDescriptor;
import com.helger.security.keystore.ITrustStoreDescriptor;

/**
 * This class contains an implementation of {@link IAS4CryptoFactory} in which case the
 * {@link KeyStore} is available in memory and the settings are NOT read from a file. Created for
 * https://github.com/phax/phase4/issues/28
 *
 * @author Philip Helger
 * @since 0.9.7
 */
@ThreadSafe
public class AS4CryptoFactoryInMemoryKeyStore extends AbstractAS4CryptoFactory
{
  /**
   * The default password of the Java runtime trust store (cacerts).
   *
   * @since 5.0.0
   */
  public static final String DEFAULT_CACERTS_PASSWORD = "changeit";

  private final KeyStore m_aKeyStore;
  private final String m_sKeyAlias;
  private final char [] m_aKeyPassword;
  private final KeyStore m_aTrustStore;

  private final SimpleReadWriteLock m_aRWLock = new SimpleReadWriteLock ();
  @GuardedBy ("m_aRWLock")
  private String m_sCACertsPassword = DEFAULT_CACERTS_PASSWORD;
  // Lazy initialized
  @GuardedBy ("m_aRWLock")
  private Merlin m_aCrypto;

  /**
   * Constructor using the key store and trust store descriptors.
   *
   * @param aKeyStoreDesc
   *        The key store descriptor. May not be <code>null</code>.
   * @param aTrustStoreDesc
   *        The trust store descriptor. May be <code>null</code> in which case the global JRE CA
   *        certs list will be used.
   * @since 3.0.0
   */
  public AS4CryptoFactoryInMemoryKeyStore (@NonNull final IKeyStoreAndKeyDescriptor aKeyStoreDesc,
                                           @Nullable final ITrustStoreDescriptor aTrustStoreDesc)
  {
    this (aKeyStoreDesc.loadKeyStore ().getKeyStore (),
          aKeyStoreDesc.getKeyAlias (),
          aKeyStoreDesc.getKeyPassword (),
          aTrustStoreDesc == null ? null : aTrustStoreDesc.loadTrustStore ().getKeyStore ());
  }

  /**
   * Default constructor.
   *
   * @param aKeyStore
   *        The key store to be used. May not be <code>null</code>.
   * @param sKeyAlias
   *        The key alias to be used. May neither be <code>null</code> nor empty.
   * @param aKeyPassword
   *        The key password to be used. May not be <code>null</code> but maybe empty.
   * @param aTrustStore
   *        The optional trust store to be used. If none is provided the default Java runtime
   *        truststore (cacerts) is used.
   */
  public AS4CryptoFactoryInMemoryKeyStore (@NonNull final KeyStore aKeyStore,
                                           @NonNull @Nonempty final String sKeyAlias,
                                           final char @NonNull [] aKeyPassword,
                                           @Nullable final KeyStore aTrustStore)
  {
    ValueEnforcer.notNull (aKeyStore, "KeyStore");
    ValueEnforcer.notEmpty (sKeyAlias, "KeyAlias");
    ValueEnforcer.notNull (aKeyPassword, "KeyPassword");
    m_aKeyStore = aKeyStore;
    m_sKeyAlias = sKeyAlias;
    m_aKeyPassword = aKeyPassword;
    m_aTrustStore = aTrustStore;
  }

  /**
   * Lazily create a {@link Crypto} instance using the key store and trust store from the
   * constructor. Removed "final" in v3 to allow users to use a different {@link Crypto}
   * implementation if needed.
   */
  @NonNull
  public Crypto getCrypto (@NonNull final ECryptoMode eCryptoMode)
  {
    final Merlin ret = m_aRWLock.readLockedGet ( () -> m_aCrypto);
    if (ret != null)
      return ret;

    return m_aRWLock.writeLockedGet ( () -> {
      // Another thread may have created it in the meantime
      Merlin aCrypto = m_aCrypto;
      if (aCrypto == null)
      {
        // This constructor does not load anything from a file
        // Load cacerts only if no trust store is configured
        aCrypto = new Merlin (m_aTrustStore == null, m_sCACertsPassword);
        aCrypto.setKeyStore (m_aKeyStore);
        aCrypto.setTrustStore (m_aTrustStore);
        // Publish only the completely configured instance
        m_aCrypto = aCrypto;
      }
      return aCrypto;
    });
  }

  /**
   * @return The password of the Java runtime trust store (cacerts). It is only used if no trust
   *         store was provided in the constructor. Defaults to {@value #DEFAULT_CACERTS_PASSWORD}.
   * @since 5.0.0
   */
  @NonNull
  public final String getCACertsPassword ()
  {
    return m_aRWLock.readLockedGet ( () -> m_sCACertsPassword);
  }

  /**
   * Set the password of the Java runtime trust store (cacerts), if it differs from the default
   * {@value #DEFAULT_CACERTS_PASSWORD}. It is only used if no trust store was provided in the
   * constructor. A {@link Crypto} instance that was already created is discarded, so that the next
   * call to {@link #getCrypto(ECryptoMode)} uses the new password.
   *
   * @param sCACertsPassword
   *        The cacerts password to use. May not be <code>null</code>.
   * @return this for chaining
   * @since 5.0.0
   */
  @NonNull
  public final AS4CryptoFactoryInMemoryKeyStore setCACertsPassword (@NonNull final String sCACertsPassword)
  {
    ValueEnforcer.notNull (sCACertsPassword, "CACertsPassword");
    m_aRWLock.writeLocked ( () -> {
      m_sCACertsPassword = sCACertsPassword;
      // Force re-creation with the new password
      m_aCrypto = null;
    });
    return this;
  }

  @NonNull
  public final KeyStore getKeyStore ()
  {
    return m_aKeyStore;
  }

  @NonNull
  public final String getKeyAlias ()
  {
    return m_sKeyAlias;
  }

  public char @Nullable [] getKeyPasswordPerAliasCharArray (@Nullable final String sSearchKeyAlias)
  {
    // Use case insensitive compare, depends on the keystore type
    if (m_sKeyAlias != null && sSearchKeyAlias != null && m_sKeyAlias.equalsIgnoreCase (sSearchKeyAlias))
      return m_aKeyPassword;

    return null;
  }

  @Nullable
  public final KeyStore getTrustStore ()
  {
    return m_aTrustStore;
  }

  @Override
  public String toString ()
  {
    return new ToStringGenerator (this).append ("KeyStore?", m_aKeyStore != null)
                                       .append ("KeyAlias", m_sKeyAlias)
                                       .appendPassword ("KeyPassword")
                                       .append ("TrustStore?", m_aTrustStore != null)
                                       .appendPassword ("CACertsPassword")
                                       .getToString ();
  }
}
