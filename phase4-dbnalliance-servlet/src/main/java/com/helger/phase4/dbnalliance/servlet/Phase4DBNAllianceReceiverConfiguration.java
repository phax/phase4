/*
 * Copyright (C) 2025-2026 Philip Helger (www.helger.com)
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
package com.helger.phase4.dbnalliance.servlet;

import java.security.cert.X509Certificate;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.base.builder.IBuilder;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.string.StringHelper;
import com.helger.base.tostring.ToStringGenerator;
import com.helger.peppolid.factory.IIdentifierFactory;
import com.helger.peppolid.factory.SimpleIdentifierFactory;
import com.helger.security.certificate.TrustedCAChecker;
import com.helger.security.revocation.CertificateRevocationCheckerDefaults;
import com.helger.security.revocation.ERevocationCheckMode;
import com.helger.smpclient.bdxr2.IBDXR2ServiceMetadataProvider;

/**
 * This class contains the "per-request" data of
 * {@link Phase4DBNAllianceDefaultReceiverConfiguration}.
 *
 * @author Philip Helger
 */
@NotThreadSafe
public final class Phase4DBNAllianceReceiverConfiguration
{
  private final boolean m_bReceiverCheckEnabled;
  private final IBDXR2ServiceMetadataProvider m_aSMPClient;
  private final String m_sAS4EndpointURL;
  private final X509Certificate m_aAPCertificate;
  private final IIdentifierFactory m_aIdentifierFactory;
  private final boolean m_bPerformXHEValueChecks;
  private final TrustedCAChecker m_aAPCAChecker;
  private final boolean m_bAPRevocationSoftFail;
  private final ERevocationCheckMode m_eAPRevocationCheckMode;

  /**
   * Constructor
   *
   * @param bReceiverCheckEnabled
   *        <code>true</code> if the receiver checks are enabled, <code>false</code> otherwise
   * @param aSMPClient
   *        The SMP metadata provider to be used. May not be <code>null</code> if receiver checks
   *        are enabled.
   * @param sAS4EndpointURL
   *        The endpoint URL to check against. May neither be <code>null</code> nor empty if
   *        receiver checks are enabled.
   * @param aAPCertificate
   *        The AP certificate to be used for compatibility. May not be <code>null</code> if
   *        receiver checks are enabled.
   * @param aIdentifierFactory
   *        The identifier factory to be used for parsing identifiers, e.g. from the XHE. May not be <code>null</code>.
   * @param bPerformXHEValueChecks
   *        <code>true</code> if XHE value checks should be performed.
   * @param aAPCAChecker
   *        The DBNAlliance AP CA checker. May not be <code>null</code>.
   * @param bAPRevocationSoftFail
   *        <code>true</code> to accept
   *        {@link com.helger.security.certificate.ECertificateCheckResult#REVOCATION_STATUS_UNKNOWN}
   *        from the AP CA checker as valid, <code>false</code> to treat it as invalid. Defaults to
   *        {@link CertificateRevocationCheckerDefaults#isAllowSoftFail()}. Applies to the inbound
   *        signing certificate check.
   * @param eAPRevocationCheckMode
   *        Override for the revocation check mode of the inbound signing certificate check.
   *        <code>null</code> (the default) means "use the JVM-wide default from
   *        {@link CertificateRevocationCheckerDefaults}". Use {@link ERevocationCheckMode#NONE} to
   *        disable the revocation check. The validity and the trust chain of the certificate are
   *        always checked.
   * @since 5.0.0
   */
  public Phase4DBNAllianceReceiverConfiguration (final boolean bReceiverCheckEnabled,
                                                 @Nullable final IBDXR2ServiceMetadataProvider aSMPClient,
                                                 @Nullable final String sAS4EndpointURL,
                                                 @Nullable final X509Certificate aAPCertificate,
                                                 @NonNull final IIdentifierFactory aIdentifierFactory,
                                                 final boolean bPerformXHEValueChecks,
                                                 @NonNull final TrustedCAChecker aAPCAChecker,
                                                 final boolean bAPRevocationSoftFail,
                                                 @Nullable final ERevocationCheckMode eAPRevocationCheckMode)
  {
    if (bReceiverCheckEnabled)
      ValueEnforcer.notNull (aSMPClient, "SMPClient");
    if (bReceiverCheckEnabled)
      ValueEnforcer.notEmpty (sAS4EndpointURL, "AS4EndpointURL");
    if (bReceiverCheckEnabled)
      ValueEnforcer.notNull (aAPCertificate, "APCertificate");
    ValueEnforcer.notNull (aIdentifierFactory, "IdentifierFactory");
    m_bReceiverCheckEnabled = bReceiverCheckEnabled;
    m_aSMPClient = aSMPClient;
    m_sAS4EndpointURL = sAS4EndpointURL;
    m_aAPCertificate = aAPCertificate;
    m_aIdentifierFactory = aIdentifierFactory;
    m_bPerformXHEValueChecks = bPerformXHEValueChecks;
    m_aAPCAChecker = aAPCAChecker;
    m_bAPRevocationSoftFail = bAPRevocationSoftFail;
    m_eAPRevocationCheckMode = eAPRevocationCheckMode;
  }

  public boolean isReceiverCheckEnabled ()
  {
    return m_bReceiverCheckEnabled;
  }

  /**
   * @return The SMP client object that should be used for the SMP lookup. It is customizable
   *         because it depends either on the SML or a direct URL to the SMP may be provided. Never
   *         <code>null</code> if receiver checks are enabled.
   * @see #isReceiverCheckEnabled()
   */
  @Nullable
  public IBDXR2ServiceMetadataProvider getSMPClient ()
  {
    return m_aSMPClient;
  }

  /**
   * @return The URL of this AP to compare to against the SMP lookup result upon retrieval. Neither
   *         <code>null</code> nor empty if receiver checks are enabled.
   * @see #isReceiverCheckEnabled()
   */
  @Nullable
  public String getAS4EndpointURL ()
  {
    return m_sAS4EndpointURL;
  }

  /**
   * @return The certificate of this AP to compare to against the SMP lookup result upon retrieval.
   *         Never <code>null</code> if receiver checks are enabled.
   * @see #isReceiverCheckEnabled()
   */
  @NonNull
  public X509Certificate getAPCertificate ()
  {
    return m_aAPCertificate;
  }

  /**
   * @return The identifier factory to be used for parsing identifiers, e.g. from the XHE.
   */
  @NonNull
  public IIdentifierFactory getIdentifierFactory ()
  {
    return m_aIdentifierFactory;
  }

  public boolean isPerformXHEValueChecks ()
  {
    return m_bPerformXHEValueChecks;
  }

  /**
   * @return The DBNAlliance CA checker to be used. Must not be <code>null</code>.
   */
  @NonNull
  public TrustedCAChecker getAPCAChecker ()
  {
    return m_aAPCAChecker;
  }

  /**
   * @return <code>true</code> to accept
   *         {@link com.helger.security.certificate.ECertificateCheckResult#REVOCATION_STATUS_UNKNOWN}
   *         from the AP CA checker as valid (soft-fail), <code>false</code> to treat it as invalid.
   *         Applies to the inbound signing certificate check.
   * @since 4.5.0
   */
  public boolean isAPRevocationSoftFail ()
  {
    return m_bAPRevocationSoftFail;
  }

  /**
   * @return The revocation check mode override applied during the inbound signing certificate
   *         check. <code>null</code> means "use the JVM-wide default from
   *         {@link CertificateRevocationCheckerDefaults}".
   * @since 5.0.0
   */
  @Nullable
  public ERevocationCheckMode getAPRevocationCheckMode ()
  {
    return m_eAPRevocationCheckMode;
  }

  @Override
  public String toString ()
  {
    return new ToStringGenerator (null).append ("ReceiverCheckEnabled", m_bReceiverCheckEnabled)
                                       .append ("SMPClient", m_aSMPClient)
                                       .append ("AS4EndpointURL", m_sAS4EndpointURL)
                                       .append ("APCertificate", m_aAPCertificate)
                                       .append ("IdentifierFactory", m_aIdentifierFactory)
                                       .append ("PerformXHEValueChecks", m_bPerformXHEValueChecks)
                                       .append ("APCAChecker", m_aAPCAChecker)
                                       .append ("APRevocationSoftFail", m_bAPRevocationSoftFail)
                                       .append ("APRevocationCheckMode", m_eAPRevocationCheckMode)
                                       .getToString ();
  }

  /**
   * @return An empty builder instance. Never <code>null</code>.
   */
  @NonNull
  public static Phase4DBNAllianceReceiverConfigurationBuilder builder ()
  {
    return new Phase4DBNAllianceReceiverConfigurationBuilder ();
  }

  /**
   * Create a builder instance with the data of the provided object already filled in.
   *
   * @param aSrc
   *        The source {@link Phase4DBNAllianceReceiverConfiguration} to take the data from. May not
   *        be <code>null</code>.
   * @return A non-<code>null</code> filled builder instance.
   */
  @NonNull
  public static Phase4DBNAllianceReceiverConfigurationBuilder builder (@NonNull final Phase4DBNAllianceReceiverConfiguration aSrc)
  {
    return new Phase4DBNAllianceReceiverConfigurationBuilder (aSrc);
  }

  /**
   * A builder for class {@link Phase4DBNAllianceReceiverConfiguration}.
   *
   * @author Philip Helger
   */
  public static class Phase4DBNAllianceReceiverConfigurationBuilder implements
                                                                    IBuilder <Phase4DBNAllianceReceiverConfiguration>
  {
    private boolean m_bReceiverCheckEnabled;
    private IBDXR2ServiceMetadataProvider m_aSMPClient;
    private String m_sAS4EndpointURL;
    private X509Certificate m_aAPCertificate;
    private IIdentifierFactory m_aIdentifierFactory;
    private boolean m_bPerformXHEValueChecks;
    private TrustedCAChecker m_aAPCAChecker;
    private boolean m_bAPRevocationSoftFail = CertificateRevocationCheckerDefaults.isAllowSoftFail ();
    private ERevocationCheckMode m_eAPRevocationCheckMode;

    public Phase4DBNAllianceReceiverConfigurationBuilder ()
    {}

    public Phase4DBNAllianceReceiverConfigurationBuilder (@NonNull final Phase4DBNAllianceReceiverConfiguration aSrc)
    {
      ValueEnforcer.notNull (aSrc, "Src");
      receiverCheckEnabled (aSrc.isReceiverCheckEnabled ()).serviceMetadataProvider (aSrc.getSMPClient ())
                                                           .as4EndpointUrl (aSrc.getAS4EndpointURL ())
                                                           .apCertificate (aSrc.getAPCertificate ())
                                                           .identifierFactory (aSrc.getIdentifierFactory ())
                                                           .performXHEValueChecks (aSrc.isPerformXHEValueChecks ())
                                                           .apCAChecker (aSrc.getAPCAChecker ())
                                                           .apRevocationSoftFail (aSrc.isAPRevocationSoftFail ())
                                                           .apRevocationCheckMode (aSrc.getAPRevocationCheckMode ());
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder receiverCheckEnabled (final boolean b)
    {
      m_bReceiverCheckEnabled = b;
      return this;
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder serviceMetadataProvider (@Nullable final IBDXR2ServiceMetadataProvider a)
    {
      m_aSMPClient = a;
      return this;
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder as4EndpointUrl (@Nullable final String s)
    {
      m_sAS4EndpointURL = s;
      return this;
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder apCertificate (@Nullable final X509Certificate a)
    {
      m_aAPCertificate = a;
      return this;
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder identifierFactorySimple ()
    {
      return identifierFactory (SimpleIdentifierFactory.INSTANCE);
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder identifierFactory (@Nullable final IIdentifierFactory a)
    {
      m_aIdentifierFactory = a;
      return this;
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder performXHEValueChecks (final boolean b)
    {
      m_bPerformXHEValueChecks = b;
      return this;
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder apCAChecker (@Nullable final TrustedCAChecker a)
    {
      m_aAPCAChecker = a;
      return this;
    }

    /**
     * Enable or disable revocation soft-fail for the inbound signing certificate check. When
     * enabled, an undeterminable revocation status (e.g. unreachable CRL distribution point with no
     * working OCSP fallback) is logged at WARN level and the message is accepted. All other invalid
     * states (revoked, expired, untrusted issuer, ...) still cause the message to be rejected.
     *
     * @param b
     *        <code>true</code> to accept
     *        {@link com.helger.security.certificate.ECertificateCheckResult#REVOCATION_STATUS_UNKNOWN}
     *        as valid, <code>false</code> to treat it as invalid.
     * @return this for chaining
     * @since 4.5.0
     */
    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder apRevocationSoftFail (final boolean b)
    {
      m_bAPRevocationSoftFail = b;
      return this;
    }

    /**
     * Override the revocation check mode for the inbound signing certificate check on a per-receive
     * basis.
     *
     * @param e
     *        The revocation check mode to use. <code>null</code> (the default) means "use the
     *        JVM-wide default from {@link CertificateRevocationCheckerDefaults}". Use
     *        {@link ERevocationCheckMode#NONE} to disable the revocation check.
     * @return this for chaining
     * @since 5.0.0
     */
    @NonNull
    public Phase4DBNAllianceReceiverConfigurationBuilder apRevocationCheckMode (@Nullable final ERevocationCheckMode e)
    {
      m_eAPRevocationCheckMode = e;
      return this;
    }

    @NonNull
    public Phase4DBNAllianceReceiverConfiguration build ()
    {
      if (m_bReceiverCheckEnabled)
      {
        if (m_aSMPClient == null)
          throw new IllegalStateException ("The SMP Client must be provided");
        if (StringHelper.isEmpty (m_sAS4EndpointURL))
          throw new IllegalStateException ("Our AS4 Endpoint URL must be provided");
        if (m_aAPCertificate == null)
          throw new IllegalStateException ("Our AS4 AP certificate must be provided");
      }
      if (m_aIdentifierFactory == null)
        throw new IllegalStateException ("The Identifier Factory must be provided");
      if (m_aAPCAChecker == null)
        throw new IllegalStateException ("The DBNAlliance AP CA checker must be provided");

      return new Phase4DBNAllianceReceiverConfiguration (m_bReceiverCheckEnabled,
                                                         m_aSMPClient,
                                                         m_sAS4EndpointURL,
                                                         m_aAPCertificate,
                                                         m_aIdentifierFactory,
                                                         m_bPerformXHEValueChecks,
                                                         m_aAPCAChecker,
                                                         m_bAPRevocationSoftFail,
                                                         m_eAPRevocationCheckMode);
    }
  }
}
