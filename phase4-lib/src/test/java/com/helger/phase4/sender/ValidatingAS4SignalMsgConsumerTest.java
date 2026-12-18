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
package com.helger.phase4.sender;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.nio.charset.StandardCharsets;

import org.jspecify.annotations.NonNull;
import org.junit.Test;
import org.w3c.dom.Document;

import com.helger.annotation.Nonempty;
import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.ICommonsList;
import com.helger.datetime.helper.PDTFactory;
import com.helger.http.header.HttpHeaderMap;
import com.helger.mime.CMimeType;
import com.helger.phase4.client.AS4ClientBuiltMessage;
import com.helger.phase4.client.AS4ClientSentMessage;
import com.helger.phase4.ebms3header.Ebms3Receipt;
import com.helger.phase4.ebms3header.Ebms3SignalMessage;
import com.helger.phase4.ebms3header.MessagePartNRInformation;
import com.helger.phase4.ebms3header.NonRepudiationInformation;
import com.helger.phase4.messaging.http.HttpXMLEntity;
import com.helger.phase4.util.Phase4Exception;
import com.helger.xml.XMLFactory;
import com.helger.xsds.xmldsig.DigestMethodType;
import com.helger.xsds.xmldsig.ReferenceType;
import com.helger.xsds.xmldsig.TransformType;
import com.helger.xsds.xmldsig.TransformsType;

/**
 * Test class for class {@link ValidatingAS4SignalMsgConsumer}.
 *
 * @author Philip Helger
 */
public final class ValidatingAS4SignalMsgConsumerTest
{
  private static final class CollectingResultHandler implements IAS4SignalMessageValidationResultHandler
  {
    private int m_nSuccess;
    private final ICommonsList <String> m_aErrors = new CommonsArrayList <> ();
    private int m_nNotApplicable;

    public void onSuccess ()
    {
      m_nSuccess++;
    }

    public void onError (@NonNull @Nonempty final String sErrorMsg)
    {
      m_aErrors.add (sErrorMsg);
    }

    public void onNotApplicable ()
    {
      m_nNotApplicable++;
    }
  }

  @NonNull
  private static ReferenceType _createRef (@NonNull final String sURI, @NonNull final String sDigestValue)
  {
    final ReferenceType ret = new ReferenceType ();
    ret.setURI (sURI);
    final TransformsType aTransforms = new TransformsType ();
    final TransformType aTransform = new TransformType ();
    aTransform.setAlgorithm ("http://www.w3.org/2001/10/xml-exc-c14n#");
    aTransforms.addTransform (aTransform);
    ret.setTransforms (aTransforms);
    final DigestMethodType aDigestMethod = new DigestMethodType ();
    aDigestMethod.setAlgorithm ("http://www.w3.org/2001/04/xmlenc#sha256");
    ret.setDigestMethod (aDigestMethod);
    ret.setDigestValue (sDigestValue.getBytes (StandardCharsets.UTF_8));
    return ret;
  }

  @NonNull
  private static AS4ClientSentMessage <byte []> _createSentMessage (@NonNull final ICommonsList <ReferenceType> aSentRefs)
  {
    final Document aDoc = XMLFactory.newDocument ();
    aDoc.appendChild (aDoc.createElement ("root"));
    final AS4ClientBuiltMessage aBuiltMsg = new AS4ClientBuiltMessage ("test@phase4",
                                                                       new HttpXMLEntity (aDoc,
                                                                                          CMimeType.APPLICATION_XML),
                                                                       aSentRefs);
    return new AS4ClientSentMessage <> (aBuiltMsg,
                                        null,
                                        null,
                                        new HttpHeaderMap (),
                                        null,
                                        PDTFactory.getCurrentOffsetDateTime ())
    {};
  }

  @NonNull
  private static Ebms3SignalMessage _createReceipt (@NonNull final ReferenceType... aReceivedRefs)
  {
    final NonRepudiationInformation aNRR = new NonRepudiationInformation ();
    for (final ReferenceType aRef : aReceivedRefs)
    {
      final MessagePartNRInformation aInfo = new MessagePartNRInformation ();
      aInfo.setReference (aRef);
      aNRR.addMessagePartNRInformation (aInfo);
    }
    final Ebms3Receipt aReceipt = new Ebms3Receipt ();
    aReceipt.addAny (aNRR);
    final Ebms3SignalMessage ret = new Ebms3SignalMessage ();
    ret.setReceipt (aReceipt);
    return ret;
  }

  @NonNull
  private static CollectingResultHandler _validate (@NonNull final ICommonsList <ReferenceType> aSentRefs,
                                                    @NonNull final Ebms3SignalMessage aSignalMsg) throws Phase4Exception
  {
    final CollectingResultHandler aHdl = new CollectingResultHandler ();
    new ValidatingAS4SignalMsgConsumer (_createSentMessage (aSentRefs), null, aHdl).handleSignalMessage (aSignalMsg,
                                                                                                         null,
                                                                                                         null);
    return aHdl;
  }

  @Test
  public void testMatchingInAnyOrder () throws Phase4Exception
  {
    final ICommonsList <ReferenceType> aSentRefs = new CommonsArrayList <> (_createRef ("#a", "1"),
                                                                            _createRef ("cid:b", "2"));

    CollectingResultHandler aHdl = _validate (aSentRefs,
                                              _createReceipt (_createRef ("#a", "1"), _createRef ("cid:b", "2")));
    assertEquals (1, aHdl.m_nSuccess);
    assertTrue (aHdl.m_aErrors.isEmpty ());
    assertEquals (0, aHdl.m_nNotApplicable);

    aHdl = _validate (aSentRefs, _createReceipt (_createRef ("cid:b", "2"), _createRef ("#a", "1")));
    assertEquals (1, aHdl.m_nSuccess);
    assertTrue (aHdl.m_aErrors.isEmpty ());
  }

  @Test
  public void testDuplicateReceivedReferenceDoesNotCoverMissingOne () throws Phase4Exception
  {
    final ICommonsList <ReferenceType> aSentRefs = new CommonsArrayList <> (_createRef ("#a", "1"),
                                                                            _createRef ("cid:b", "2"));

    final CollectingResultHandler aHdl = _validate (aSentRefs,
                                                    _createReceipt (_createRef ("#a", "1"), _createRef ("#a", "1")));
    assertEquals (0, aHdl.m_nSuccess);
    // One for the duplicate received reference, one for the missing sent one
    assertEquals (2, aHdl.m_aErrors.size ());
  }

  @Test
  public void testMissingChangedAndAdditionalReferences () throws Phase4Exception
  {
    final ICommonsList <ReferenceType> aSentRefs = new CommonsArrayList <> (_createRef ("#a", "1"),
                                                                            _createRef ("cid:b", "2"));

    // Missing
    CollectingResultHandler aHdl = _validate (aSentRefs, _createReceipt (_createRef ("#a", "1")));
    assertEquals (0, aHdl.m_nSuccess);
    assertFalse (aHdl.m_aErrors.isEmpty ());

    // Changed digest value
    aHdl = _validate (aSentRefs, _createReceipt (_createRef ("#a", "1"), _createRef ("cid:b", "3")));
    assertEquals (0, aHdl.m_nSuccess);
    assertFalse (aHdl.m_aErrors.isEmpty ());

    // Additional
    aHdl = _validate (aSentRefs,
                      _createReceipt (_createRef ("#a", "1"), _createRef ("cid:b", "2"), _createRef ("cid:c", "3")));
    assertEquals (0, aHdl.m_nSuccess);
    assertFalse (aHdl.m_aErrors.isEmpty ());

    // MessagePartIdentifier instead of a Reference
    final Ebms3SignalMessage aSignalMsg = _createReceipt (_createRef ("#a", "1"), _createRef ("cid:b", "2"));
    final MessagePartNRInformation aInfo = new MessagePartNRInformation ();
    aInfo.setMessagePartIdentifier ("cid:b");
    ((NonRepudiationInformation) aSignalMsg.getReceipt ().getAnyAtIndex (0)).addMessagePartNRInformation (aInfo);
    aHdl = _validate (aSentRefs, aSignalMsg);
    assertEquals (0, aHdl.m_nSuccess);
    assertFalse (aHdl.m_aErrors.isEmpty ());
  }

  @Test
  public void testNotApplicable () throws Phase4Exception
  {
    final ICommonsList <ReferenceType> aSentRefs = new CommonsArrayList <> (_createRef ("#a", "1"));

    // Receipt without NRR
    final Ebms3SignalMessage aSignalMsg = new Ebms3SignalMessage ();
    final Ebms3Receipt aReceipt = new Ebms3Receipt ();
    aReceipt.addAny ("no NRR");
    aSignalMsg.setReceipt (aReceipt);
    final CollectingResultHandler aHdl = _validate (aSentRefs, aSignalMsg);
    assertEquals (0, aHdl.m_nSuccess);
    assertTrue (aHdl.m_aErrors.isEmpty ());
    assertEquals (1, aHdl.m_nNotApplicable);
  }
}
