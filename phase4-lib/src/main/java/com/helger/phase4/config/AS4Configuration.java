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
package com.helger.phase4.config;

import java.io.File;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import com.helger.annotation.CheckForSigned;
import com.helger.annotation.concurrent.GuardedBy;
import com.helger.annotation.concurrent.ThreadSafe;
import com.helger.base.CGlobal;
import com.helger.base.concurrent.SimpleReadWriteLock;
import com.helger.base.debug.GlobalDebug;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.equals.EqualsHelper;
import com.helger.base.string.StringParser;
import com.helger.config.ConfigFactory;
import com.helger.config.IConfig;
import com.helger.config.fallback.ConfigWithFallback;
import com.helger.config.fallback.IConfigWithFallback;
import com.helger.config.source.MultiConfigurationValueProvider;
import com.helger.phase4.duplicate.EAS4IncomingDuplicateHandling;
import com.helger.phase4.logging.Phase4LoggerFactory;

/**
 * This class contains the central phase4 configuration. <br>
 * Note: this class should not depend on any other phase4 class to avoid startup issues, and cyclic
 * dependencies.
 *
 * @author Philip Helger
 * @since 0.11.0
 */
@ThreadSafe
public final class AS4Configuration
{
  /**
   * The boolean property to enable in-memory managers.
   */
  public static final String PROPERTY_PHASE4_MANAGER_INMEMORY = "phase4.manager.inmemory";
  public static final boolean DEFAULT_PHASE4_MANAGER_INMEMORY = true;

  /**
   * The boolean property to enable synchronization of sign/verify and encrypt/decrypt.
   */
  public static final String PROPERTY_PHASE4_WSS4J_SYNCSECURITY = "phase4.wss4j.syncsecurity";
  public static final boolean DEFAULT_PHASE4_WSS4J_SYNCSECURITY = false;

  /**
   * The duration property for the incoming message duplicate disposal time. Supports the unit-less
   * form (e.g. <code>10m</code>, <code>1h 30m</code>) since v4.5.0.
   */
  public static final String PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL = "phase4.incoming.duplicatedisposal";
  /**
   * The legacy property for the incoming message duplicate disposal time, expressed in minutes. Use
   * {@link #PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL} with the unit-less form instead.
   */
  public static final String PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL_MINUTES = "phase4.incoming.duplicatedisposal.minutes";
  public static final Duration DEFAULT_PHASE4_INCOMING_DUPLICATEDISPOSAL_DURATION = Duration.ofMinutes (10);

  /**
   * The property to define how an incoming duplicate message is handled. Valid values are the IDs
   * of {@link EAS4IncomingDuplicateHandling}: <code>error</code> (answer with the ebMS Error
   * <code>EBMS:4001</code>), <code>dismiss</code> (do not invoke the SPIs, but return the usual
   * Receipt) and <code>process</code> (invoke the SPIs again and return the usual Receipt).
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_DUPLICATE_HANDLING = "phase4.incoming.duplicate.handling";
  public static final EAS4IncomingDuplicateHandling DEFAULT_PHASE4_INCOMING_DUPLICATE_HANDLING = EAS4IncomingDuplicateHandling.DEFAULT;
  /**
   * The legacy boolean property to define whether an incoming duplicate message is answered with an
   * ebMS Error (<code>true</code>) or silently dismissed (<code>false</code>). It is only evaluated
   * if {@link #PROPERTY_PHASE4_INCOMING_DUPLICATE_HANDLING} is not configured. Use
   * {@link #PROPERTY_PHASE4_INCOMING_DUPLICATE_HANDLING} instead.
   *
   * @since 4.8.1
   */
  @Deprecated (forRemoval = true, since = "5.0.0")
  public static final String PROPERTY_PHASE4_INCOMING_DUPLICATE_RETURNERROR = "phase4.incoming.duplicate.returnerror";

  /**
   * The int property for the maximum size of the header section of a single MIME part of an
   * incoming multipart message, in bytes.
   *
   * @since 4.6.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES = "phase4.incoming.mime.maxpartheadersize.bytes";
  public static final int DEFAULT_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES = 64 * CGlobal.BYTES_PER_KILOBYTE;
  /**
   * The minimum value accepted for
   * {@link #PROPERTY_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES}. Smaller configured values
   * are rejected, as they would not even fit the mandatory MIME part headers.
   *
   * @since 4.6.0
   */
  public static final int MIN_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES = CGlobal.BYTES_PER_KILOBYTE;

  /**
   * The long property for the maximum size of a single incoming message, in bytes. A value &lt; 0
   * disables the check.
   *
   * @since 4.6.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_MAX_MESSAGE_SIZE_BYTES = "phase4.incoming.maxmessagesize.bytes";
  public static final long DEFAULT_PHASE4_INCOMING_MAX_MESSAGE_SIZE_BYTES = CGlobal.BYTES_PER_GIGABYTE;

  /**
   * The int property for the maximum number of attachments of a single incoming message. A value
   * &lt; 0 disables the check.
   *
   * @since 4.6.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_MAX_ATTACHMENT_COUNT = "phase4.incoming.maxattachmentcount";
  public static final int DEFAULT_PHASE4_INCOMING_MAX_ATTACHMENT_COUNT = 100;

  /**
   * The long property for the maximum size of a single incoming attachment, in bytes. This limit is
   * applied to the data as received - see
   * {@link #PROPERTY_PHASE4_INCOMING_ATTACHMENT_MAX_DECOMPRESSED_SIZE_BYTES} for the decompressed
   * content. A value &lt; 0 disables the check.
   *
   * @since 4.6.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_ATTACHMENT_MAX_SIZE_BYTES = "phase4.incoming.attachment.maxsize.bytes";
  public static final long DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_SIZE_BYTES = CGlobal.BYTES_PER_GIGABYTE;

  /**
   * The long property for the maximum size of the decompressed content of a single incoming
   * attachment, in bytes. A value &lt; 0 disables the check.
   *
   * @since 4.6.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_ATTACHMENT_MAX_DECOMPRESSED_SIZE_BYTES = "phase4.incoming.attachment.maxdecompressedsize.bytes";
  public static final long DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_DECOMPRESSED_SIZE_BYTES = CGlobal.BYTES_PER_GIGABYTE;

  /**
   * The long property for the maximum ratio of decompressed to compressed bytes of a single
   * incoming attachment. A value &lt; 0 disables the check.
   *
   * @since 4.6.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_ATTACHMENT_MAX_COMPRESSION_RATIO = "phase4.incoming.attachment.maxcompressionratio";
  public static final long DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_COMPRESSION_RATIO = 1000;

  /**
   * The boolean property that defines, if the signature of an incoming message must cover all
   * relevant message parts or not. Which parts these are, is defined by the AS4 profile - see
   * <code>IAS4ProfileValidator.getRequiredSignedParts(boolean)</code>.
   *
   * @since 4.6.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_SIGNATURE_REQUIRE_FULL_COVERAGE = "phase4.incoming.signature.requirefullcoverage";
  public static final boolean DEFAULT_PHASE4_INCOMING_SIGNATURE_REQUIRE_FULL_COVERAGE = true;

  /**
   * The boolean property that defines, if the security settings of the effective PMode leg are
   * enforced on incoming UserMessages. If enabled, an incoming UserMessage must be signed, if the
   * PMode leg defines a signature algorithm, and it must be encrypted, if the PMode leg defines an
   * encryption algorithm. Signal messages are not affected.
   *
   * @since 4.8.0
   */
  public static final String PROPERTY_PHASE4_INCOMING_SECURITY_ENFORCE_PMODE = "phase4.incoming.security.enforcepmode";
  public static final boolean DEFAULT_PHASE4_INCOMING_SECURITY_ENFORCE_PMODE = true;

  /**
   * The boolean property that defines if a pushed incoming UserMessage on leg 1 with an
   * <code>eb:MessageId</code> that is not a valid RFC 2822 <code>msg-id</code> is rejected with
   * <code>EBMS:0009</code>. If disabled, only a warning is logged. All other incoming messages only
   * lead to a warning anyway, and the message IDs of outgoing messages are always checked.
   *
   * @since 4.8.4
   */
  public static final String PROPERTY_PHASE4_INCOMING_STRICT_MESSAGE_IDS = "phase4.incoming.strict.messageids";
  public static final boolean DEFAULT_PHASE4_INCOMING_STRICT_MESSAGE_IDS = true;

  /**
   * The int property for the maximum size of the HTTP response to an outgoing message, in bytes, if
   * the response is read into memory (e.g. a Receipt, an Error or a SOAP Fault). Larger responses
   * are rejected and not retried. A value &lt; 0 disables the check.
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_OUTGOING_RESPONSE_MAX_SIZE_BYTES = "phase4.outgoing.response.maxsize.bytes";
  public static final int DEFAULT_PHASE4_OUTGOING_RESPONSE_MAX_SIZE_BYTES = 100 * CGlobal.BYTES_PER_MEGABYTE;

  /**
   * The boolean property to define if the NRR (<code>NonRepudiationInformation</code>) of a received
   * AS4 Receipt must match the DSig references of the sent UserMessage. If enabled, a mismatch lets
   * <code>sendMessageAndCheckForReceipt</code> fail with
   * <code>EAS4UserMessageSendResult.INVALID_SIGNAL_MESSAGE_RECEIVED</code>. If disabled, a mismatch
   * is only reported to the signal message validation result handler (which logs it by default).
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_OUTGOING_STRICT_RECEIPT_NRR = "phase4.outgoing.strict.receiptnrr";
  public static final boolean DEFAULT_PHASE4_OUTGOING_STRICT_RECEIPT_NRR = true;

  /**
   * The string property with the ID of the default AS4 profile to use. It has no default value.
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_DEFAULT_PROFILE = "phase4.default.profile";

  /**
   * The legacy name of {@link #PROPERTY_PHASE4_DEFAULT_PROFILE} (before v3.0.0). It is only read if
   * {@link #PROPERTY_PHASE4_DEFAULT_PROFILE} is not configured.
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_PROFILE_LEGACY = "phase4.profile";

  /**
   * The string property with the base path for dumping files. Relative paths are resolved against
   * the application startup directory.
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_DUMP_PATH = "phase4.dump.path";
  public static final String DEFAULT_PHASE4_DUMP_PATH = "phase4-dumps";

  /**
   * The string property with the endpoint address of "our" AP for comparison. It has no default
   * value.
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_ENDPOINT_ADDRESS = "phase4.endpoint.address";

  /**
   * The boolean property that defines if stack traces are contained in error messages.
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_ERRORMSG_INCLUDE_STACKTRACES = "phase4.errormsg.include.stacktraces";
  public static final boolean DEFAULT_PHASE4_ERRORMSG_INCLUDE_STACKTRACES = false;

  /**
   * The boolean property that defines if special Domibus compatibility is needed.
   *
   * @since 5.0.0
   */
  public static final String PROPERTY_PHASE4_COMPATIBILITY_DOMIBUS = "phase4.compatibility.domibus";
  public static final boolean DEFAULT_PHASE4_COMPATIBILITY_DOMIBUS = false;

  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (AS4Configuration.class);

  private static final MultiConfigurationValueProvider VP = ConfigFactory.createDefaultValueProvider ();
  private static final IConfigWithFallback DEFAULT_INSTANCE = new ConfigWithFallback (VP);
  private static final SimpleReadWriteLock RW_LOCK = new SimpleReadWriteLock ();
  @GuardedBy ("RW_LOCK")
  private static IConfigWithFallback s_aConfig = DEFAULT_INSTANCE;
  private static final AtomicBoolean LEGACY_DUPLICATE_RETURNERROR_WARNED = new AtomicBoolean (false);

  private AS4Configuration ()
  {}

  /**
   * @return The current global configuration. Never <code>null</code>.
   */
  @NonNull
  public static IConfigWithFallback getConfig ()
  {
    // Inline for performance
    RW_LOCK.readLock ().lock ();
    try
    {
      return s_aConfig;
    }
    finally
    {
      RW_LOCK.readLock ().unlock ();
    }
  }

  /**
   * Overwrite the global configuration. This is only needed for testing.
   *
   * @param aNewConfig
   *        The configuration to use globally. May not be <code>null</code>.
   * @return The old value of {@link IConfig}. Never <code>null</code>.
   */
  @NonNull
  public static IConfigWithFallback setConfig (@NonNull final IConfigWithFallback aNewConfig)
  {
    ValueEnforcer.notNull (aNewConfig, "NewConfig");
    final IConfigWithFallback ret;
    RW_LOCK.writeLock ().lock ();
    try
    {
      ret = s_aConfig;
      s_aConfig = aNewConfig;
    }
    finally
    {
      RW_LOCK.writeLock ().unlock ();
    }

    if (!EqualsHelper.identityEqual (ret, aNewConfig))
      LOGGER.info ("The phase4 configuration provider was changed to " + aNewConfig);
    return ret;
  }

  /**
   * @return <code>true</code> to enable the global debugging mode.
   */
  public static boolean isGlobalDebug ()
  {
    return getConfig ().getAsBoolean ("global.debug", GlobalDebug.DEFAULT_DEBUG_MODE);
  }

  /**
   * @return <code>true</code> to enable the global production mode.
   */
  public static boolean isGlobalProduction ()
  {
    return getConfig ().getAsBoolean ("global.production", GlobalDebug.DEFAULT_PRODUCTION_MODE);
  }

  /**
   * @return <code>true</code> if no startup info should be logged.
   */
  public static boolean isNoStartupInfo ()
  {
    return getConfig ().getAsBoolean ("global.nostartupinfo", true);
  }

  @NonNull
  public static String getDataPath ()
  {
    // "phase4-data" relative to application startup directory
    return getConfig ().getAsString ("global.datapath", "phase4-data");
  }

  /**
   * @return Use in-memory managers, taken from the configuration item
   *         <code>phase4.manager.inmemory</code>. Defaults to <code>true</code> since 0.11.0.
   */
  public static boolean isUseInMemoryManagers ()
  {
    if (false)
    {
      // This should work, but doesn't
      return getConfig ().getAsBoolean (PROPERTY_PHASE4_MANAGER_INMEMORY, DEFAULT_PHASE4_MANAGER_INMEMORY);
    }

    // Parse manually
    final String sValue = getConfig ().getAsString (PROPERTY_PHASE4_MANAGER_INMEMORY);
    return StringParser.parseBool (sValue, DEFAULT_PHASE4_MANAGER_INMEMORY);
  }

  /**
   * @return <code>true</code> if all WSS4J actions should be explicitly synchronized. This is
   *         needed if multiple workers sending/receiving AS4 messages from the same JVM. The
   *         configuration item is <code>phase4.wss4j.syncsecurity</code>.
   */
  public static boolean isWSS4JSynchronizedSecurity ()
  {
    if (false)
    {
      // This should work, but doesn't in all cases
      return getConfig ().getAsBoolean (PROPERTY_PHASE4_WSS4J_SYNCSECURITY, DEFAULT_PHASE4_WSS4J_SYNCSECURITY);
    }

    // Parse manually
    final String sValue = getConfig ().getAsString (PROPERTY_PHASE4_WSS4J_SYNCSECURITY);
    return StringParser.parseBool (sValue, DEFAULT_PHASE4_WSS4J_SYNCSECURITY);
  }

  /**
   * @return The handling of incoming duplicate messages. The configuration item is
   *         {@value #PROPERTY_PHASE4_INCOMING_DUPLICATE_HANDLING}. If it is not present, the legacy
   *         boolean configuration item <code>phase4.incoming.duplicate.returnerror</code> is
   *         evaluated (<code>true</code> means {@link EAS4IncomingDuplicateHandling#RETURN_ERROR},
   *         <code>false</code> means {@link EAS4IncomingDuplicateHandling#DISMISS}) and a warning
   *         is logged once. Defaults to {@link EAS4IncomingDuplicateHandling#RETURN_ERROR}. Never
   *         <code>null</code>.
   * @since 5.0.0
   */
  @NonNull
  public static EAS4IncomingDuplicateHandling getIncomingDuplicateHandling ()
  {
    final String sValue = getConfig ().getAsString (PROPERTY_PHASE4_INCOMING_DUPLICATE_HANDLING);
    if (sValue == null)
    {
      // Fall back to the legacy property
      final String sLegacyValue = getConfig ().getAsString (PROPERTY_PHASE4_INCOMING_DUPLICATE_RETURNERROR);
      if (sLegacyValue == null)
        return DEFAULT_PHASE4_INCOMING_DUPLICATE_HANDLING;

      final boolean bReturnError = StringParser.parseBool (sLegacyValue,
                                                           DEFAULT_PHASE4_INCOMING_DUPLICATE_HANDLING ==
                                                                         EAS4IncomingDuplicateHandling.RETURN_ERROR);
      final EAS4IncomingDuplicateHandling eLegacyHandling = bReturnError ? EAS4IncomingDuplicateHandling.RETURN_ERROR
                                                                         : EAS4IncomingDuplicateHandling.DISMISS;
      // This method is called for every incoming message - so warn only once
      if (LEGACY_DUPLICATE_RETURNERROR_WARNED.compareAndSet (false, true))
        LOGGER.warn ("The configuration item '" +
                     PROPERTY_PHASE4_INCOMING_DUPLICATE_RETURNERROR +
                     "' is deprecated and will be removed in a future major version. Please use '" +
                     PROPERTY_PHASE4_INCOMING_DUPLICATE_HANDLING +
                     "=" +
                     eLegacyHandling.getID () +
                     "' instead.");
      return eLegacyHandling;
    }

    final EAS4IncomingDuplicateHandling eHandling = EAS4IncomingDuplicateHandling.getFromIDOrNull (sValue.trim ());
    if (eHandling == null)
    {
      LOGGER.warn ("The value '" +
                   sValue +
                   "' of the configuration item '" +
                   PROPERTY_PHASE4_INCOMING_DUPLICATE_HANDLING +
                   "' is invalid - using the default '" +
                   DEFAULT_PHASE4_INCOMING_DUPLICATE_HANDLING.getID () +
                   "' instead");
      return DEFAULT_PHASE4_INCOMING_DUPLICATE_HANDLING;
    }
    return eHandling;
  }

  /**
   * @return The AS4 profile to use, taken from the configuration item
   *         {@value #PROPERTY_PHASE4_DEFAULT_PROFILE} (changed in 3.0.0; was
   *         {@value #PROPERTY_PHASE4_PROFILE_LEGACY} before). May be <code>null</code>.
   */
  @Nullable
  public static String getDefaultAS4ProfileID ()
  {
    return getConfig ().getAsStringOrFallback (PROPERTY_PHASE4_DEFAULT_PROFILE, PROPERTY_PHASE4_PROFILE_LEGACY);
  }

  /**
   * @return the duration the message IDs of incoming messages are stored for duplication check.
   *         Taken from the configuration item {@value #PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL}
   *         (using the unit-less form like <code>10m</code> or <code>1h 30m</code>) with fallback
   *         to the legacy item {@value #PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL_MINUTES} (a
   *         plain number of minutes). By default this is 10 minutes. Never <code>null</code>.
   * @since 4.5.0
   */
  @NonNull
  public static Duration getIncomingDuplicateDisposal ()
  {
    final Duration aDur = getConfig ().getAsConfigDuration (PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL,
                                                            sErr -> LOGGER.warn ("Invalid duration value for configuration key '" +
                                                                                 PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL +
                                                                                 "': " +
                                                                                 sErr));
    if (aDur != null)
      return aDur;

    final long nLegacyMinutes = getConfig ().getAsLong (PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL_MINUTES, -1);
    if (nLegacyMinutes >= 0)
    {
      LOGGER.warn ("Configuration key '" +
                   PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL_MINUTES +
                   "' uses the deprecated per-unit-suffix format. Please migrate to the unit-less form '" +
                   PROPERTY_PHASE4_INCOMING_DUPLICATEDISPOSAL +
                   "' with values like '10m' or '1h 30m'. Per-unit-suffix keys will be removed in a future major version.");
      return Duration.ofMinutes (nLegacyMinutes);
    }

    return DEFAULT_PHASE4_INCOMING_DUPLICATEDISPOSAL_DURATION;
  }

  /**
   * @return The dumping base path. Taken from the configuration item
   *         {@value #PROPERTY_PHASE4_DUMP_PATH}. Defaults to {@value #DEFAULT_PHASE4_DUMP_PATH}.
   * @see #getDumpBasePathFile() for the same data as a {@link File}
   */
  @NonNull
  public static String getDumpBasePath ()
  {
    // Relative to application startup directory
    return getConfig ().getAsString (PROPERTY_PHASE4_DUMP_PATH, DEFAULT_PHASE4_DUMP_PATH);
  }

  /**
   * @return The dumping base path as a {@link File}. Taken from the configuration item
   *         {@value #PROPERTY_PHASE4_DUMP_PATH}.
   * @see #getDumpBasePath() for the plain String
   */
  @NonNull
  public static File getDumpBasePathFile ()
  {
    return new File (getDumpBasePath ()).getAbsoluteFile ();
  }

  /**
   * @return The endpoint address of "our" AP for comparison. Taken from the configuration item
   *         {@value #PROPERTY_PHASE4_ENDPOINT_ADDRESS}. For Peppol this is e.g. required to have the
   *         `https` protocol in production mode.
   */
  @Nullable
  public static String getThisEndpointAddress ()
  {
    return getConfig ().getAsString (PROPERTY_PHASE4_ENDPOINT_ADDRESS);
  }

  /**
   * @return <code>true</code> if stack traces should be contained in error messages,
   *         <code>false</code> if not. Taken from the configuration item
   *         {@value #PROPERTY_PHASE4_ERRORMSG_INCLUDE_STACKTRACES}. Defaults to
   *         {@value #DEFAULT_PHASE4_ERRORMSG_INCLUDE_STACKTRACES}.
   * @since 2.7.5
   */
  public static boolean isIncludeStackTraceInErrorMessages ()
  {
    // Changed default to false in v3.0.2
    return getConfig ().getAsBoolean (PROPERTY_PHASE4_ERRORMSG_INCLUDE_STACKTRACES,
                                      DEFAULT_PHASE4_ERRORMSG_INCLUDE_STACKTRACES);
  }

  /**
   * Check if special Domibus compatibility is needed or not. This is e.g. needed in environments
   * where there are multiple Domibus nodes.
   *
   * @return <code>true</code> if advanced Domibus compatibility is needed, <code>false</code> if
   *         not. Taken from the configuration item {@value #PROPERTY_PHASE4_COMPATIBILITY_DOMIBUS}.
   *         Defaults to {@value #DEFAULT_PHASE4_COMPATIBILITY_DOMIBUS}.
   * @since 4.0.1
   */
  public static boolean isCompatibilityModeDomibus ()
  {
    return getConfig ().getAsBoolean (PROPERTY_PHASE4_COMPATIBILITY_DOMIBUS, DEFAULT_PHASE4_COMPATIBILITY_DOMIBUS);
  }

  /**
   * @return The maximum size of the header section of a single MIME part of an incoming multipart
   *         message, in bytes. Defaults to
   *         {@link #DEFAULT_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES}. Configured values
   *         below {@link #MIN_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES} are rejected and
   *         replaced with the default value.
   * @since 4.6.0
   */
  public static int getIncomingMimeMaxPartHeaderSizeBytes ()
  {
    final int nConfiguredValue = getConfig ().getAsInt (PROPERTY_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES,
                                                        DEFAULT_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES);
    if (nConfiguredValue < MIN_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES)
    {
      LOGGER.warn ("The configured value " +
                   nConfiguredValue +
                   " of configuration key '" +
                   PROPERTY_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES +
                   "' is smaller than the allowed minimum of " +
                   MIN_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES +
                   " bytes and is therefore ignored - using the default value of " +
                   DEFAULT_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES +
                   " bytes instead");
      return DEFAULT_PHASE4_INCOMING_MIME_MAX_PART_HEADER_SIZE_BYTES;
    }
    return nConfiguredValue;
  }

  /**
   * @return The maximum size of a single incoming message, in bytes. Defaults to
   *         {@link #DEFAULT_PHASE4_INCOMING_MAX_MESSAGE_SIZE_BYTES}. A value &lt; 0 means "no
   *         limit".
   * @since 4.6.0
   */
  @CheckForSigned
  public static long getIncomingMaxMessageSizeBytes ()
  {
    return getConfig ().getAsLong (PROPERTY_PHASE4_INCOMING_MAX_MESSAGE_SIZE_BYTES,
                                   DEFAULT_PHASE4_INCOMING_MAX_MESSAGE_SIZE_BYTES);
  }

  /**
   * @return The maximum number of attachments of a single incoming message. Defaults to
   *         {@value #DEFAULT_PHASE4_INCOMING_MAX_ATTACHMENT_COUNT}. A value &lt; 0 means "no
   *         limit".
   * @since 4.6.0
   */
  @CheckForSigned
  public static int getIncomingMaxAttachmentCount ()
  {
    return getConfig ().getAsInt (PROPERTY_PHASE4_INCOMING_MAX_ATTACHMENT_COUNT,
                                  DEFAULT_PHASE4_INCOMING_MAX_ATTACHMENT_COUNT);
  }

  /**
   * @return The maximum size of a single incoming attachment, in bytes, as received. Defaults to
   *         {@link #DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_SIZE_BYTES}. A value &lt; 0 means "no
   *         limit".
   * @since 4.6.0
   */
  @CheckForSigned
  public static long getIncomingAttachmentMaxSizeBytes ()
  {
    return getConfig ().getAsLong (PROPERTY_PHASE4_INCOMING_ATTACHMENT_MAX_SIZE_BYTES,
                                   DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_SIZE_BYTES);
  }

  /**
   * @return The maximum size of the decompressed content of a single incoming attachment, in bytes.
   *         Defaults to {@link #DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_DECOMPRESSED_SIZE_BYTES}. A
   *         value &lt; 0 means "no limit".
   * @since 4.6.0
   */
  @CheckForSigned
  public static long getIncomingAttachmentMaxDecompressedSizeBytes ()
  {
    return getConfig ().getAsLong (PROPERTY_PHASE4_INCOMING_ATTACHMENT_MAX_DECOMPRESSED_SIZE_BYTES,
                                   DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_DECOMPRESSED_SIZE_BYTES);
  }

  /**
   * @return The maximum ratio of decompressed to compressed bytes of a single incoming attachment.
   *         Defaults to {@value #DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_COMPRESSION_RATIO}. A value
   *         &lt; 0 means "no limit".
   * @since 4.6.0
   */
  @CheckForSigned
  public static long getIncomingAttachmentMaxCompressionRatio ()
  {
    return getConfig ().getAsLong (PROPERTY_PHASE4_INCOMING_ATTACHMENT_MAX_COMPRESSION_RATIO,
                                   DEFAULT_PHASE4_INCOMING_ATTACHMENT_MAX_COMPRESSION_RATIO);
  }

  /**
   * @return <code>true</code> if the signature of an incoming message must cover all message parts
   *         required by the AS4 profile, <code>false</code> if an incomplete signature coverage
   *         should only be logged. Defaults to
   *         {@value #DEFAULT_PHASE4_INCOMING_SIGNATURE_REQUIRE_FULL_COVERAGE}.
   * @since 4.6.0
   */
  public static boolean isIncomingSignatureRequireFullCoverage ()
  {
    return getConfig ().getAsBoolean (PROPERTY_PHASE4_INCOMING_SIGNATURE_REQUIRE_FULL_COVERAGE,
                                      DEFAULT_PHASE4_INCOMING_SIGNATURE_REQUIRE_FULL_COVERAGE);
  }

  /**
   * @return <code>true</code> if incoming UserMessages must be signed and/or encrypted as defined
   *         by the security settings of the effective PMode leg, <code>false</code> if not.
   *         Defaults to {@value #DEFAULT_PHASE4_INCOMING_SECURITY_ENFORCE_PMODE}.
   * @since 4.8.0
   */
  public static boolean isIncomingSecurityEnforcePMode ()
  {
    return getConfig ().getAsBoolean (PROPERTY_PHASE4_INCOMING_SECURITY_ENFORCE_PMODE,
                                      DEFAULT_PHASE4_INCOMING_SECURITY_ENFORCE_PMODE);
  }

  /**
   * @return <code>true</code> if a pushed incoming UserMessage on leg 1 with an invalid RFC 2822
   *         <code>eb:MessageId</code> is rejected, <code>false</code> if only a warning is logged.
   *         Defaults to {@value #DEFAULT_PHASE4_INCOMING_STRICT_MESSAGE_IDS}.
   * @since 4.8.4
   */
  public static boolean isIncomingStrictMessageIDs ()
  {
    return getConfig ().getAsBoolean (PROPERTY_PHASE4_INCOMING_STRICT_MESSAGE_IDS,
                                      DEFAULT_PHASE4_INCOMING_STRICT_MESSAGE_IDS);
  }

  /**
   * @return The maximum size of the HTTP response to an outgoing message, in bytes, if the response
   *         is read into memory. Defaults to {@link #DEFAULT_PHASE4_OUTGOING_RESPONSE_MAX_SIZE_BYTES}.
   *         A value &lt; 0 means "no limit".
   * @since 5.0.0
   */
  @CheckForSigned
  public static int getOutgoingResponseMaxSizeBytes ()
  {
    return getConfig ().getAsInt (PROPERTY_PHASE4_OUTGOING_RESPONSE_MAX_SIZE_BYTES,
                                  DEFAULT_PHASE4_OUTGOING_RESPONSE_MAX_SIZE_BYTES);
  }

  /**
   * @return <code>true</code> if a received AS4 Receipt whose NRR does not match the DSig references
   *         of the sent UserMessage lets sending fail, <code>false</code> if the mismatch should only
   *         be reported to the signal message validation result handler. Defaults to
   *         {@value #DEFAULT_PHASE4_OUTGOING_STRICT_RECEIPT_NRR}.
   * @since 5.0.0
   */
  public static boolean isOutgoingStrictReceiptNrr ()
  {
    return getConfig ().getAsBoolean (PROPERTY_PHASE4_OUTGOING_STRICT_RECEIPT_NRR,
                                      DEFAULT_PHASE4_OUTGOING_STRICT_RECEIPT_NRR);
  }
}
