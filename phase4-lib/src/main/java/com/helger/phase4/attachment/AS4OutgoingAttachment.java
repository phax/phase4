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
package com.helger.phase4.attachment;

import java.io.File;
import java.nio.charset.Charset;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.OverridingMethodsMustInvokeSuper;
import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.annotation.style.ReturnsMutableCopy;
import com.helger.annotation.style.ReturnsMutableObject;
import com.helger.base.array.bytes.ByteArrayWrapper;
import com.helger.base.builder.IBuilder;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.string.StringHelper;
import com.helger.base.tostring.ToStringGenerator;
import com.helger.collection.commons.CommonsLinkedHashMap;
import com.helger.collection.commons.ICommonsOrderedMap;
import com.helger.mime.CMimeType;
import com.helger.mime.IMimeType;
import com.helger.phase4.model.message.MessageHelperMethods;

/**
 * This represents a single payload for an outgoing message.
 *
 * @author Philip Helger
 * @since 0.9.16
 */
@NotThreadSafe
public class AS4OutgoingAttachment
{
  private final ByteArrayWrapper m_aDataBytes;
  private final File m_aDataFile;
  private final String m_sContentID;
  private final String m_sFilename;
  private final IMimeType m_aMimeType;
  private final EAS4CompressionMode m_eCompressionMode;
  private final Charset m_aCharset;
  private final ICommonsOrderedMap <String, String> m_aCustomProperties;

  protected AS4OutgoingAttachment (@Nullable final ByteArrayWrapper aDataBytes,
                                   @Nullable final File aDataFile,
                                   @Nullable final String sContentID,
                                   @Nullable final String sFilename,
                                   @NonNull final IMimeType aMimeType,
                                   @Nullable final EAS4CompressionMode eCompressionMode,
                                   @Nullable final Charset aCharset,
                                   @Nullable final ICommonsOrderedMap <String, String> aCustomProperties)
  {
    ValueEnforcer.isTrue (aDataBytes != null || aDataFile != null, "SrcData or SrcFile must be present");
    ValueEnforcer.isFalse (aDataBytes != null && aDataFile != null,
                           "Either SrcData or SrcFile must be present but not both");
    ValueEnforcer.notNull (aMimeType, "MimeType");
    m_aDataBytes = aDataBytes;
    m_aDataFile = aDataFile;
    m_sContentID = sContentID;
    m_sFilename = sFilename;
    m_aMimeType = aMimeType;
    m_eCompressionMode = eCompressionMode;
    m_aCharset = aCharset;
    // Create a clone
    m_aCustomProperties = aCustomProperties != null ? aCustomProperties.getClone () : new CommonsLinkedHashMap <> ();
  }

  /**
   * @return The data to be send as a byte array. May be <code>null</code> in which case
   *         {@link #getDataFile()} has the content.
   * @since 0.14.0
   * @see #getDataFile()
   */
  @Nullable
  public final ByteArrayWrapper getDataBytes ()
  {
    return m_aDataBytes;
  }

  /**
   * @return <code>true</code> if the data is available as a byte array, <code>false</code> if it is
   *         a file.
   * @see #hasDataFile()
   */
  public final boolean hasDataBytes ()
  {
    return m_aDataBytes != null;
  }

  /**
   * @return The data to be send as a File. May be <code>null</code> in which case
   *         {@link #getDataBytes()} has the content.
   * @since 0.14.0
   * @see #getDataBytes()
   */
  @Nullable
  public final File getDataFile ()
  {
    return m_aDataFile;
  }

  /**
   * @return <code>true</code> if the data is available as a File, <code>false</code> if it is a
   *         byte array.
   * @see #hasDataBytes()
   */
  public final boolean hasDataFile ()
  {
    return m_aDataFile != null;
  }

  /**
   * @return The Content-ID to be used. May be <code>null</code>.
   */
  @Nullable
  public final String getContentID ()
  {
    return m_sContentID;
  }

  /**
   * @return The filename to be used. May be <code>null</code>.
   */
  @Nullable
  public final String getFilename ()
  {
    return m_sFilename;
  }

  /**
   * @return The MIME type to be used. May not be <code>null</code>.
   */
  @NonNull
  public final IMimeType getMimeType ()
  {
    return m_aMimeType;
  }

  /**
   * @return The compression mode to be used. May be <code>null</code>.
   */
  @Nullable
  public final EAS4CompressionMode getCompressionMode ()
  {
    return m_eCompressionMode;
  }

  /**
   * @return The character set to use. May be <code>null</code>.
   * @since 0.14.0
   */
  @Nullable
  public final Charset getCharset ()
  {
    return m_aCharset;
  }

  /**
   * @return All custom properties contained. Never <code>null</code>.
   * @since 2.8.6
   */
  @NonNull
  @ReturnsMutableObject
  public final ICommonsOrderedMap <String, String> customProperties ()
  {
    return m_aCustomProperties;
  }

  /**
   * @return All custom properties contained. Never <code>null</code>.
   * @since 2.8.6
   */
  @NonNull
  @ReturnsMutableCopy
  public final ICommonsOrderedMap <String, String> getAllCustomProperties ()
  {
    return m_aCustomProperties.getClone ();
  }

  @Override
  public String toString ()
  {
    return new ToStringGenerator (this).append ("DataBytes", m_aDataBytes)
                                       .append ("DataFile", m_aDataFile)
                                       .append ("ContentID", m_sContentID)
                                       .append ("Filename", m_sFilename)
                                       .append ("MimeType", m_aMimeType)
                                       .append ("CompressionMode", m_eCompressionMode)
                                       .append ("Charset", m_aCharset)
                                       .append ("CustomProperties", m_aCustomProperties)
                                       .getToString ();
  }

  /**
   * Create a new builder.
   *
   * @return Never <code>null</code>.
   */
  @NonNull
  public static Builder builder ()
  {
    return new Builder ();
  }

  /**
   * Builder class for class {@link AS4OutgoingAttachment}. At least "data" and "mimeType" must be
   * set.
   *
   * @author Philip Helger
   */
  public static class Builder implements IBuilder <AS4OutgoingAttachment>
  {
    private ByteArrayWrapper m_aDataBytes;
    private File m_aDataFile;
    private String m_sContentID;
    private String m_sFilename;
    private IMimeType m_aMimeType;
    private EAS4CompressionMode m_eCompressionMode;
    private Charset m_aCharset;
    private final ICommonsOrderedMap <String, String> m_aCustomProperties = new CommonsLinkedHashMap <> ();

    public Builder ()
    {}

    @NonNull
    public Builder data (final byte @Nullable [] a)
    {
      return data (a == null ? null : new ByteArrayWrapper (a, false));
    }

    @NonNull
    public Builder data (@Nullable final ByteArrayWrapper a)
    {
      m_aDataBytes = a;
      m_aDataFile = null;
      return this;
    }

    @NonNull
    public Builder data (@Nullable final File a)
    {
      m_aDataBytes = null;
      m_aDataFile = a;
      return this;
    }

    @NonNull
    public Builder reandomContentID ()
    {
      return contentID (MessageHelperMethods.createRandomContentID ());
    }

    @NonNull
    public Builder contentID (@Nullable final String s)
    {
      m_sContentID = s;
      return this;
    }

    @NonNull
    public Builder filename (@Nullable final String s)
    {
      m_sFilename = s;
      return this;
    }

    /**
     * Shortcut for <code>mimeType (CMimeType.APPLICATION_XML)</code>
     *
     * @return this for chaining
     */
    @NonNull
    public Builder mimeTypeXML ()
    {
      return mimeType (CMimeType.APPLICATION_XML);
    }

    @NonNull
    public Builder mimeType (@Nullable final IMimeType a)
    {
      m_aMimeType = a;
      return this;
    }

    /**
     * Shortcut for <code>compression (EAS4CompressionMode.GZIP)</code>
     *
     * @return this for chaining
     */
    @NonNull
    public Builder compressionGZIP ()
    {
      return compression (EAS4CompressionMode.GZIP);
    }

    @NonNull
    public Builder compression (@Nullable final EAS4CompressionMode e)
    {
      m_eCompressionMode = e;
      return this;
    }

    /**
     * Define the charset of the outgoing attachment.
     *
     * @param a
     *        The Charset to use. May be <code>null</code>.
     * @return this for chaining
     * @since 0.14.0
     */
    @NonNull
    public Builder charset (@Nullable final Charset a)
    {
      m_aCharset = a;
      return this;
    }

    /**
     * Add a single custom property.
     *
     * @param sKey
     *        They property key. May be <code>null</code>. Only properties with a
     *        non-<code>null</code> key are considered.
     * @param sValue
     *        The value to use. May be <code>null</code>.
     * @return this for chaining
     * @since 2.8.6
     */
    @NonNull
    public Builder addCustomProperty (@Nullable final String sKey, @Nullable final String sValue)
    {
      if (StringHelper.isNotEmpty (sKey))
        m_aCustomProperties.put (sKey, sValue);
      return this;
    }

    /**
     * Add the provided map of custom properties. Existing custom properties are not changed, but
     * may be overwritten.
     *
     * @param a
     *        The key-value-pairs to be added as custom properties. May be <code>null</code>.
     * @return this for chaining
     * @since 2.8.6
     */
    @NonNull
    public Builder addCustomProperties (@Nullable final ICommonsOrderedMap <String, String> a)
    {
      m_aCustomProperties.putAllIfNotNull (a);
      return this;
    }

    /**
     * Remove all existing custom properties and only use the provided one.
     *
     * @param sKey
     *        They property key. May be <code>null</code>. Only properties with a
     *        non-<code>null</code> key are considered.
     * @param sValue
     *        The value to use. May be <code>null</code>.
     * @return this for chaining
     * @since 2.8.6
     */
    @NonNull
    public Builder customProperty (@Nullable final String sKey, @Nullable final String sValue)
    {
      if (StringHelper.isNotEmpty (sKey))
      {
        m_aCustomProperties.clear ();
        m_aCustomProperties.put (sKey, sValue);
      }
      return this;
    }

    /**
     * Use the provided map of custom properties. All existing custom properties are removed.
     *
     * @param a
     *        The key-value-pairs to use as custom properties. May be <code>null</code>.
     * @return this for chaining
     * @since 2.8.6
     */
    @NonNull
    public Builder customProperties (@Nullable final ICommonsOrderedMap <String, String> a)
    {
      m_aCustomProperties.setAll (a);
      return this;
    }

    @OverridingMethodsMustInvokeSuper
    protected void checkConsistency ()
    {
      if (m_aDataBytes == null && m_aDataFile == null)
        throw new IllegalStateException ("Phase4OutgoingAttachment has no 'data' element");
      if (m_aMimeType == null)
        throw new IllegalStateException ("Phase4OutgoingAttachment has no 'mimeType' element");
    }

    @NonNull
    public AS4OutgoingAttachment build ()
    {
      checkConsistency ();
      return new AS4OutgoingAttachment (m_aDataBytes,
                                        m_aDataFile,
                                        m_sContentID,
                                        m_sFilename,
                                        m_aMimeType,
                                        m_eCompressionMode,
                                        m_aCharset,
                                        m_aCustomProperties);
    }
  }
}
