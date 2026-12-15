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
package com.helger.phase4.client;

import static org.junit.Assert.assertEquals;

import java.net.InetSocketAddress;
import java.util.List;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.annotation.Nonempty;
import com.helger.base.wrapper.Wrapper;
import com.helger.http.CHttpHeader;
import com.helger.phase4.messaging.http.BasicHttpPoster;
import com.helger.phase4.messaging.http.GenericAS4HttpResponseHandler;
import com.helger.phase4.messaging.http.HttpXMLEntity;
import com.helger.phase4.model.ESoapVersion;
import com.helger.phase4.model.message.EAS4MessageType;
import com.helger.phase4.util.AS4ResourceHelper;
import com.helger.xml.XMLFactory;
import com.sun.net.httpserver.HttpServer;

/**
 * Test class for class {@link AbstractAS4Client}.
 *
 * @author Philip Helger
 */
public final class AbstractAS4ClientTest
{
  private static final class TestClient extends AbstractAS4Client <TestClient>
  {
    TestClient (@NonNull final AS4ResourceHelper aResHelper)
    {
      super (EAS4MessageType.USER_MESSAGE, aResHelper);
    }

    @Override
    @NonNull
    public AS4ClientBuiltMessage buildMessage (@NonNull @Nonempty final String sMessageID,
                                               @Nullable final IAS4ClientBuildMessageCallback aCallback)
    {
      final Document aDoc = XMLFactory.newDocument ();
      aDoc.appendChild (aDoc.createElement ("dummy"));
      return new AS4ClientBuiltMessage (sMessageID, new HttpXMLEntity (aDoc, getSoapVersion ().getMimeType ()), null);
    }
  }

  /**
   * Send a dummy message with the provided client and return all received <code>Accept</code>
   * header values.
   */
  @Nullable
  private static List <String> _sendAndGetAcceptHeaders (@NonNull final TestClient aClient) throws Exception
  {
    final Wrapper <List <String>> aAcceptHeaders = new Wrapper <> ();
    final HttpServer aServer = HttpServer.create (new InetSocketAddress ("127.0.0.1", 0), 0);
    aServer.createContext ("/", aExchange -> {
      aAcceptHeaders.set (aExchange.getRequestHeaders ().get (CHttpHeader.ACCEPT));
      aExchange.getRequestBody ().readAllBytes ();
      aExchange.sendResponseHeaders (200, -1);
      aExchange.close ();
    });
    aServer.start ();
    try
    {
      aClient.sendMessageWithRetries ("http://127.0.0.1:" + aServer.getAddress ().getPort () + '/',
                                      aResponse -> GenericAS4HttpResponseHandler.getEntityString (aResponse.getEntity ()),
                                      null,
                                      null,
                                      null);
    }
    finally
    {
      aServer.stop (0);
    }
    return aAcceptHeaders.get ();
  }

  @Test
  public void testAcceptHeaderSoap12 () throws Exception
  {
    try (final AS4ResourceHelper aResHelper = new AS4ResourceHelper ())
    {
      final TestClient aClient = new TestClient (aResHelper);
      assertEquals (List.of ("application/soap+xml, multipart/related, */*;q=0.1"), _sendAndGetAcceptHeaders (aClient));
    }
  }

  @Test
  public void testAcceptHeaderSoap11 () throws Exception
  {
    try (final AS4ResourceHelper aResHelper = new AS4ResourceHelper ())
    {
      final TestClient aClient = new TestClient (aResHelper).setSoapVersion (ESoapVersion.SOAP_11);
      assertEquals (List.of ("text/xml, multipart/related, */*;q=0.1"), _sendAndGetAcceptHeaders (aClient));
    }
  }

  @Test
  public void testAcceptHeaderFromCustomizerWins () throws Exception
  {
    try (final AS4ResourceHelper aResHelper = new AS4ResourceHelper ())
    {
      final TestClient aClient = new TestClient (aResHelper).setHttpPoster (new BasicHttpPoster ().setHttpCustomizer (aPost -> aPost.setHeader (CHttpHeader.ACCEPT,
                                                                                                                                                "application/xml")));
      assertEquals (List.of ("application/xml"), _sendAndGetAcceptHeaders (aClient));
    }
  }

  @Test
  public void testAcceptHeaderFromCustomizerAddWins () throws Exception
  {
    try (final AS4ResourceHelper aResHelper = new AS4ResourceHelper ())
    {
      final TestClient aClient = new TestClient (aResHelper).setHttpPoster (new BasicHttpPoster ().setHttpCustomizer (aPost -> aPost.addHeader (CHttpHeader.ACCEPT,
                                                                                                                                                "application/xml")));
      assertEquals (List.of ("application/xml"), _sendAndGetAcceptHeaders (aClient));
    }
  }

  @Test
  @SuppressWarnings ("removal")
  public void testAcceptHeaderNotQuoted () throws Exception
  {
    try (final AS4ResourceHelper aResHelper = new AS4ResourceHelper ())
    {
      final TestClient aClient = new TestClient (aResHelper).setHttpPoster (new BasicHttpPoster ().setQuoteHttpHeaders (true));
      assertEquals (List.of ("application/soap+xml, multipart/related, */*;q=0.1"), _sendAndGetAcceptHeaders (aClient));
    }
  }
}
