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

import java.io.IOException;

import org.apache.hc.core5.http.ClassicHttpResponse;
import org.apache.hc.core5.http.HttpEntity;
import org.apache.hc.core5.http.ParseException;
import org.apache.hc.core5.http.io.HttpClientResponseHandler;
import org.apache.hc.core5.http.io.entity.EntityUtils;
import org.apache.hc.core5.http.message.StatusLine;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.Nonnegative;
import com.helger.annotation.concurrent.Immutable;
import com.helger.annotation.style.ReturnsMutableCopy;
import com.helger.http.CHttp;
import com.helger.phase4.config.AS4Configuration;
import com.helger.phase4.messaging.http.GenericAS4HttpResponseHandler.HttpResponseData;
import com.helger.xml.microdom.IMicroDocument;
import com.helger.xml.microdom.serialize.MicroReader;

/**
 * This is a specific HTTP client response handler. Compared to the default ones I usually use, it
 * can pass through content even if an HTTP error occurred.
 *
 * @author Philip Helger
 * @since 4.1.1
 */
@Immutable
public class GenericAS4HttpResponseHandler implements HttpClientResponseHandler <HttpResponseData>
{
  public static record HttpResponseData (@NonNull StatusLine statusLine, @NonNull HttpEntity entity)
  {
    @Nonnegative
    public int getStatusCode ()
    {
      return statusLine.getStatusCode ();
    }
  }

  public static final GenericAS4HttpResponseHandler INSTANCE = new GenericAS4HttpResponseHandler ();

  private GenericAS4HttpResponseHandler ()
  {}

  @NonNull
  public HttpResponseData handleResponse (@NonNull final ClassicHttpResponse aHttpResponse) throws IOException
  {
    final StatusLine aStatusLine = new StatusLine (aHttpResponse);
    final HttpEntity aEntity = aHttpResponse.getEntity ();

    // HTTP 401 is always a hard failure, because no credentials can be provided on retry
    if (aStatusLine.getStatusCode () == CHttp.HTTP_UNAUTHORIZED)
      throw new AS4HttpUnauthorizedException (aStatusLine.toString ());

    // All other HTTP status codes are passed through
    return new HttpResponseData (aStatusLine, aEntity);
  }

  /**
   * Read the content of an HTTP response entity into memory, rejecting responses that are larger
   * than the provided maximum size. Other than
   * {@link EntityUtils#toByteArray(HttpEntity, int)}, an oversized response is never silently
   * truncated.
   *
   * @param aEntity
   *        The HTTP entity to read. May not be <code>null</code>.
   * @param nMaxSizeBytes
   *        The maximum number of bytes to read. A value &lt; 0 means "no limit".
   * @return The content of the entity. May be <code>null</code> if the entity has no content.
   * @throws AS4HttpResponseTooLargeException
   *         if the entity content is larger than the provided maximum size
   * @throws IOException
   *         in case of a read error
   * @since 5.0.0
   */
  @Nullable
  @ReturnsMutableCopy
  public static byte [] getEntityBytes (@NonNull final HttpEntity aEntity, final int nMaxSizeBytes) throws IOException
  {
    if (nMaxSizeBytes < 0 || nMaxSizeBytes == Integer.MAX_VALUE)
    {
      // No limit - EntityUtils already rejects content lengths > Integer.MAX_VALUE
      return EntityUtils.toByteArray (aEntity, Integer.MAX_VALUE);
    }

    // Read one byte more than allowed to detect an oversized response
    final byte [] ret = EntityUtils.toByteArray (aEntity, nMaxSizeBytes + 1);
    if (ret != null && ret.length > nMaxSizeBytes)
      throw new AS4HttpResponseTooLargeException (nMaxSizeBytes);
    return ret;
  }

  /**
   * Read the content of an HTTP response entity into memory, rejecting responses that are larger
   * than {@link AS4Configuration#getOutgoingResponseMaxSizeBytes()}.
   *
   * @param aEntity
   *        The HTTP entity to read. May not be <code>null</code>.
   * @return The content of the entity. May be <code>null</code> if the entity has no content.
   * @throws AS4HttpResponseTooLargeException
   *         if the entity content is larger than the configured maximum size
   * @throws IOException
   *         in case of a read error
   * @since 5.0.0
   */
  @Nullable
  @ReturnsMutableCopy
  public static byte [] getEntityBytes (@NonNull final HttpEntity aEntity) throws IOException
  {
    return getEntityBytes (aEntity, AS4Configuration.getOutgoingResponseMaxSizeBytes ());
  }

  /**
   * Read the content of an HTTP entity into a String, rejecting content that has more characters
   * than the provided maximum. The character set is taken from the entity's content type and
   * defaults to UTF-8. Other than {@link EntityUtils#toString(HttpEntity, int)}, oversized content
   * is never silently truncated.
   *
   * @param aEntity
   *        The HTTP entity to read. May not be <code>null</code>.
   * @param nMaxChars
   *        The maximum number of characters to read. A value &lt; 0 means "no limit".
   * @return The content of the entity. May be <code>null</code> if the entity has no content.
   * @throws AS4HttpResponseTooLargeException
   *         if the entity content has more characters than the provided maximum
   * @throws IOException
   *         in case of a read error
   * @throws ParseException
   *         if the content type of the entity cannot be parsed
   * @since 5.0.0
   */
  @Nullable
  public static String getEntityString (@NonNull final HttpEntity aEntity, final int nMaxChars) throws IOException,
                                                                                                ParseException
  {
    if (nMaxChars < 0 || nMaxChars == Integer.MAX_VALUE)
    {
      // No limit - EntityUtils already rejects content lengths > Integer.MAX_VALUE
      return EntityUtils.toString (aEntity, Integer.MAX_VALUE);
    }

    // Read one character more than allowed to detect an oversized content
    final String ret = EntityUtils.toString (aEntity, nMaxChars + 1);
    if (ret != null && ret.length () > nMaxChars)
      throw new AS4HttpResponseTooLargeException (nMaxChars);
    return ret;
  }

  /**
   * Read the content of an HTTP response entity into a String, rejecting content that has more
   * characters than {@link AS4Configuration#getOutgoingResponseMaxSizeBytes()}. As every character
   * takes at least one byte, this is never stricter than the byte limit of
   * {@link #getEntityBytes(HttpEntity)}.
   *
   * @param aEntity
   *        The HTTP entity to read. May not be <code>null</code>.
   * @return The content of the entity. May be <code>null</code> if the entity has no content.
   * @throws AS4HttpResponseTooLargeException
   *         if the entity content has more characters than the configured maximum
   * @throws IOException
   *         in case of a read error
   * @throws ParseException
   *         if the content type of the entity cannot be parsed
   * @since 5.0.0
   */
  @Nullable
  public static String getEntityString (@NonNull final HttpEntity aEntity) throws IOException, ParseException
  {
    return getEntityString (aEntity, AS4Configuration.getOutgoingResponseMaxSizeBytes ());
  }

  @NonNull
  public static HttpClientResponseHandler <byte []> getHandlerByteArray ()
  {
    return aHttpResponse -> {
      // Accepts all response codes
      final HttpResponseData aResponseData = INSTANCE.handleResponse (aHttpResponse);
      return getEntityBytes (aResponseData.entity);
    };
  }

  @NonNull
  public static HttpClientResponseHandler <IMicroDocument> getHandlerMicroDom ()
  {
    return aHttpResponse -> {
      // Accepts all response codes
      final HttpResponseData aResponseData = INSTANCE.handleResponse (aHttpResponse);
      final byte [] aXMLBytes = getEntityBytes (aResponseData.entity);
      return MicroReader.readMicroXML (aXMLBytes);
    };
  }
}
