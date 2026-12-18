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
package com.helger.phase4.model.pmode;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.Nonempty;
import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.annotation.style.MustImplementEqualsAndHashcode;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.equals.EqualsHelper;
import com.helger.base.hashcode.HashCodeGenerator;
import com.helger.base.state.EChange;
import com.helger.base.tostring.ToStringGenerator;
import com.helger.base.type.ObjectType;
import com.helger.phase4.model.EMEP;
import com.helger.phase4.model.EMEPBinding;
import com.helger.phase4.model.pmode.leg.PModeLeg;
import com.helger.photon.security.object.StubObject;
import com.helger.tenancy.AbstractBusinessObject;

/**
 * Default implementation of {@link IPMode}
 *
 * @author Philip Helger
 */
@NotThreadSafe
@MustImplementEqualsAndHashcode
public class PMode extends AbstractBusinessObject implements IPMode
{
  public static final ObjectType OT = new ObjectType ("as4.pmode");

  /**
   * 1.(PMode.Initiator and its subelements are optional if PMode.Responder is present.) Qualifies
   * the party initiating the MEP (see Section 2.2.3). A user message initiating an MEP instance
   * under this P-Mode must have its <code>eb:Messaging/eb:UserMessage/eb:PartyInfo/eb:From</code>
   * element contain the same <code>PartyId</code> elements as the <code>PartyId</code> elements
   * defined in this parameter. Any user message sent to the initiator must have its
   * <code>eb:PartyInfo/eb:To</code> map to or be compatible with this parameter.<br>
   * Role: Name of the role assumed by the party sending the first message of this MEP. Either the
   * message element <code>eb:Messaging/eb:UserMessage/eb:PartyInfo/eb:From/eb:Role</code> or the
   * element <code>eb:Messaging/eb:UserMessage/eb:PartyInfo/eb:To/eb:Role</code> of each message in
   * this MEP must have this value, depending on the direction of message transfer.<br>
   * Authorization: Describe authorization information for messages sent by Initiator. These
   * parameters need to be matched by a <code>wsse:UsernameToken</code> element in a message (in a
   * security header only intended for authorization) for this message to be processed successfully
   * on receiver side - here by Responder MSH.
   */
  private PModeParty m_aInitiator;

  /**
   * (PMode.Responder and its subelements are optional if PMode.Initiator is present.) Qualifies the
   * party responding to the initiator party in this MEP. Any user message sent to the responder
   * must have its <code>eb:Messaging/eb:UserMessage/eb:PartyInfo/eb:To</code> element contain the
   * same <code>PartyId</code> elements as the <code>PartyId</code> elements defined in this
   * parameter.<br>
   * Role: Name of the role assumed by the party receiving the first message of this MEP. Either the
   * message element <code>eb:Messaging/eb:UserMessage/eb:PartyInfo/eb:From/eb:Role</code> or the
   * element <code>eb:Messaging/eb:UserMessage/eb:PartyInfo/eb:To/eb:Role</code> of each message in
   * this MEP must have this value, depending on the direction of message transfer.<br>
   * Authorization: Describe authorization information for messages sent by Responder. These
   * parameters need to be matched by a <code>wsse:UsernameToken</code> element in a message (in a
   * security header only intended for authorization) for this message to be processed successfully
   * on receiver side - here by Initiator MSH.
   */
  private PModeParty m_aResponder;

  /**
   * The reference to the agreement governing this message exchange (maps to
   * <code>eb:AgreementRef</code> in message header).
   */
  private String m_sAgreement;

  /** The type of ebMS MEP associated with this P-Mode. */
  private EMEP m_eMEP = EMEP.DEFAULT_EBMS;

  /**
   * The transport channel binding assigned to the MEP (push, pull, sync, push-and-push,
   * push-and-pull, pull-and-push, pull-and-pull, ...).
   */
  private EMEPBinding m_eMEPBinding = EMEPBinding.DEFAULT_EBMS;

  private PModeLeg m_aLeg1;
  private PModeLeg m_aLeg2;

  /**
   * PayloadService is only used in the AS4 - Profile, to mark the compression type.
   */
  private PModePayloadService m_aPayloadService;

  private PModeReceptionAwareness m_aPModeReceptionAwareness;

  public PMode (@NonNull @Nonempty final String sPModeID,
                @NonNull final PModeParty aInitiator,
                @NonNull final PModeParty aResponder,
                @NonNull final String sAgreement,
                @NonNull final EMEP eMEP,
                @NonNull final EMEPBinding eMEPBinding,
                @NonNull final PModeLeg aLeg1,
                @Nullable final PModeLeg aLeg2,
                @Nullable final PModePayloadService aPayloadService,
                @Nullable final PModeReceptionAwareness aReceptionAwareness)
  {
    this (StubObject.createForCurrentUserAndID (sPModeID),
          aInitiator,
          aResponder,
          sAgreement,
          eMEP,
          eMEPBinding,
          aLeg1,
          aLeg2,
          aPayloadService,
          aReceptionAwareness);
  }

  PMode (@NonNull final StubObject aObject,
         @NonNull final PModeParty aInitiator,
         @NonNull final PModeParty aResponder,
         @NonNull final String sAgreement,
         @NonNull final EMEP eMEP,
         @NonNull final EMEPBinding eMEPBinding,
         @NonNull final PModeLeg aLeg1,
         @Nullable final PModeLeg aLeg2,
         @Nullable final PModePayloadService aPayloadService,
         @Nullable final PModeReceptionAwareness aReceptionAwareness)
  {
    super (aObject);
    setInitiator (aInitiator);
    setResponder (aResponder);
    setAgreement (sAgreement);
    setMEP (eMEP);
    setMEPBinding (eMEPBinding);
    setLeg1 (aLeg1);
    setLeg2 (aLeg2);
    setPayloadService (aPayloadService);
    setReceptionAwareness (aReceptionAwareness);
  }

  @NonNull
  public final ObjectType getObjectType ()
  {
    return OT;
  }

  @Nullable
  public final PModeParty getInitiator ()
  {
    return m_aInitiator;
  }

  @NonNull
  public final EChange setInitiator (@Nullable final PModeParty aInitiator)
  {
    if (EqualsHelper.equals (aInitiator, m_aInitiator))
      return EChange.UNCHANGED;
    m_aInitiator = aInitiator;
    return EChange.CHANGED;
  }

  @Nullable
  public final PModeParty getResponder ()
  {
    return m_aResponder;
  }

  @NonNull
  public final EChange setResponder (@Nullable final PModeParty aResponder)
  {
    if (EqualsHelper.equals (aResponder, m_aResponder))
      return EChange.UNCHANGED;
    m_aResponder = aResponder;
    return EChange.CHANGED;
  }

  @Nullable
  public final String getAgreement ()
  {
    return m_sAgreement;
  }

  @NonNull
  public final EChange setAgreement (@Nullable final String sAgreement)
  {
    if (EqualsHelper.equals (sAgreement, m_sAgreement))
      return EChange.UNCHANGED;
    m_sAgreement = sAgreement;
    return EChange.CHANGED;
  }

  @NonNull
  public final EMEP getMEP ()
  {
    return m_eMEP;
  }

  @NonNull
  public final EChange setMEP (@NonNull final EMEP eMEP)
  {
    ValueEnforcer.notNull (eMEP, "MEP");
    if (eMEP.equals (m_eMEP))
      return EChange.UNCHANGED;
    m_eMEP = eMEP;
    return EChange.CHANGED;
  }

  @NonNull
  public final EMEPBinding getMEPBinding ()
  {
    return m_eMEPBinding;
  }

  @NonNull
  public final EChange setMEPBinding (@NonNull final EMEPBinding eMEPBinding)
  {
    ValueEnforcer.notNull (eMEPBinding, "MEPBinding");
    if (eMEPBinding.equals (m_eMEPBinding))
      return EChange.UNCHANGED;
    m_eMEPBinding = eMEPBinding;
    return EChange.CHANGED;
  }

  @Nullable
  public final PModeLeg getLeg1 ()
  {
    return m_aLeg1;
  }

  @NonNull
  public final EChange setLeg1 (@Nullable final PModeLeg aLeg1)
  {
    if (EqualsHelper.equals (aLeg1, m_aLeg1))
      return EChange.UNCHANGED;
    m_aLeg1 = aLeg1;
    return EChange.CHANGED;
  }

  @Nullable
  public final PModeLeg getLeg2 ()
  {
    return m_aLeg2;
  }

  @NonNull
  public final EChange setLeg2 (@Nullable final PModeLeg aLeg2)
  {
    if (EqualsHelper.equals (aLeg2, m_aLeg2))
      return EChange.UNCHANGED;
    m_aLeg2 = aLeg2;
    return EChange.CHANGED;
  }

  @Nullable
  public final PModePayloadService getPayloadService ()
  {
    return m_aPayloadService;
  }

  @NonNull
  public final EChange setPayloadService (@Nullable final PModePayloadService aPayloadService)
  {
    if (EqualsHelper.equals (aPayloadService, m_aPayloadService))
      return EChange.UNCHANGED;
    m_aPayloadService = aPayloadService;
    return EChange.CHANGED;
  }

  @Nullable
  public final PModeReceptionAwareness getReceptionAwareness ()
  {
    return m_aPModeReceptionAwareness;
  }

  @NonNull
  public final EChange setReceptionAwareness (@Nullable final PModeReceptionAwareness aPModeReceptionAwareness)
  {
    if (EqualsHelper.equals (aPModeReceptionAwareness, m_aPModeReceptionAwareness))
      return EChange.UNCHANGED;
    m_aPModeReceptionAwareness = aPModeReceptionAwareness;
    return EChange.CHANGED;
  }

  @Override
  public boolean equals (final Object o)
  {
    if (o == this)
      return true;
    if (o == null || !getClass ().equals (o.getClass ()))
      return false;
    final PMode rhs = (PMode) o;
    return getID ().equals (rhs.getID ());
  }

  @Override
  public int hashCode ()
  {
    return new HashCodeGenerator (this).append (getID ()).getHashCode ();
  }

  @Override
  public String toString ()
  {
    return ToStringGenerator.getDerived (super.toString ())
                            .append ("Initiator", m_aInitiator)
                            .append ("Responder", m_aResponder)
                            .append ("Agreement", m_sAgreement)
                            .append ("MEP", m_eMEP)
                            .append ("MEPBinding", m_eMEPBinding)
                            .append ("Leg1", m_aLeg1)
                            .append ("Leg2", m_aLeg2)
                            .append ("PayloadService", m_aPayloadService)
                            .append ("ReceptionAwareness", m_aPModeReceptionAwareness)
                            .getToString ();
  }
}
