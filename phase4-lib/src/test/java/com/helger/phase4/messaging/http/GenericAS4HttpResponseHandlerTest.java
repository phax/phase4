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

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

import org.apache.hc.core5.http.ContentType;
import org.apache.hc.core5.http.ParseException;
import org.apache.hc.core5.http.io.entity.ByteArrayEntity;
import org.junit.Test;

import com.helger.phase4.config.AS4Configuration;

/**
 * Test class for class {@link GenericAS4HttpResponseHandler}.
 *
 * @author Philip Helger
 */
public final class GenericAS4HttpResponseHandlerTest
{
  private static final byte [] DATA = { 1, 2, 3, 4, 5, 6, 7, 8, 9, 10 };

  // Contains characters that take more than one byte in UTF-8
  private static final String TEXT = "Grüße aus Österreich";

  private static ByteArrayEntity _createEntity ()
  {
    return new ByteArrayEntity (DATA, ContentType.APPLICATION_OCTET_STREAM);
  }

  private static ByteArrayEntity _createTextEntity ()
  {
    return new ByteArrayEntity (TEXT.getBytes (StandardCharsets.UTF_8), ContentType.TEXT_PLAIN.withCharset (StandardCharsets.UTF_8));
  }

  @Test
  public void testGetEntityBytesWithinLimit () throws IOException
  {
    assertArrayEquals (DATA, GenericAS4HttpResponseHandler.getEntityBytes (_createEntity (), 100));
    // Exactly the limit
    assertArrayEquals (DATA, GenericAS4HttpResponseHandler.getEntityBytes (_createEntity (), DATA.length));
    // No limit
    assertArrayEquals (DATA, GenericAS4HttpResponseHandler.getEntityBytes (_createEntity (), -1));
    assertArrayEquals (DATA, GenericAS4HttpResponseHandler.getEntityBytes (_createEntity (), Integer.MAX_VALUE));
    // Configured default
    assertArrayEquals (DATA, GenericAS4HttpResponseHandler.getEntityBytes (_createEntity ()));
  }

  @Test
  public void testGetEntityBytesTooLarge () throws IOException
  {
    for (final int nMax : new int [] { 0, 1, DATA.length - 1 })
      try
      {
        GenericAS4HttpResponseHandler.getEntityBytes (_createEntity (), nMax);
        fail ("Expected an exception for a maximum of " + nMax + " bytes");
      }
      catch (final AS4HttpResponseTooLargeException ex)
      {
        // expected
      }
  }

  @Test
  public void testGetEntityStringWithinLimit () throws IOException, ParseException
  {
    assertEquals (TEXT, GenericAS4HttpResponseHandler.getEntityString (_createTextEntity (), 100));
    // Exactly the limit - the limit is in characters, not in bytes
    assertEquals (TEXT, GenericAS4HttpResponseHandler.getEntityString (_createTextEntity (), TEXT.length ()));
    // No limit
    assertEquals (TEXT, GenericAS4HttpResponseHandler.getEntityString (_createTextEntity (), -1));
    assertEquals (TEXT, GenericAS4HttpResponseHandler.getEntityString (_createTextEntity (), Integer.MAX_VALUE));
    // Configured default
    assertEquals (TEXT, GenericAS4HttpResponseHandler.getEntityString (_createTextEntity ()));
  }

  @Test
  public void testGetEntityStringTooLarge () throws IOException, ParseException
  {
    for (final int nMax : new int [] { 0, 1, TEXT.length () - 1 })
      try
      {
        GenericAS4HttpResponseHandler.getEntityString (_createTextEntity (), nMax);
        fail ("Expected an exception for a maximum of " + nMax + " characters");
      }
      catch (final AS4HttpResponseTooLargeException ex)
      {
        // expected
      }
  }

  @Test
  public void testDefaultMaxSize ()
  {
    assertEquals (100 * 1024 * 1024, AS4Configuration.DEFAULT_PHASE4_OUTGOING_RESPONSE_MAX_SIZE_BYTES);
    assertEquals (AS4Configuration.DEFAULT_PHASE4_OUTGOING_RESPONSE_MAX_SIZE_BYTES,
                  AS4Configuration.getOutgoingResponseMaxSizeBytes ());
  }
}
