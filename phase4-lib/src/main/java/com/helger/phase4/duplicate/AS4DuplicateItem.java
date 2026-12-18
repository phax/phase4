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
package com.helger.phase4.duplicate;

import java.time.OffsetDateTime;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.Nonempty;
import com.helger.annotation.concurrent.Immutable;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.equals.EqualsHelper;
import com.helger.base.hashcode.HashCodeGenerator;
import com.helger.base.tostring.ToStringGenerator;
import com.helger.phase4.mgr.MetaAS4Manager;

/**
 * This class represents a single "duplication check" item. It works for incoming and outgoing
 * duplication checks
 *
 * @author Martin Bayerl
 * @author Philip Helger
 */
@Immutable
public class AS4DuplicateItem implements IAS4DuplicateItem
{
  private final OffsetDateTime m_aDT;
  private final String m_sMessageID;
  private final String m_sProfileID;
  private final String m_sPModeID;

  public AS4DuplicateItem (@NonNull @Nonempty final String sMessageID,
                           @Nullable final String sProfileID,
                           @Nullable final String sPModeID)
  {
    this (MetaAS4Manager.getTimestampMgr ().getCurrentDateTime (), sMessageID, sProfileID, sPModeID);
  }

  public AS4DuplicateItem (@NonNull final OffsetDateTime aDT,
                           @NonNull @Nonempty final String sMessageID,
                           @Nullable final String sProfileID,
                           @Nullable final String sPModeID)
  {
    m_aDT = ValueEnforcer.notNull (aDT, "DT");
    m_sMessageID = ValueEnforcer.notEmpty (sMessageID, "MessageID");
    m_sProfileID = sProfileID;
    m_sPModeID = sPModeID;
  }

  @NonNull
  public final OffsetDateTime getDateTime ()
  {
    return m_aDT;
  }

  /**
   * @return The message ID. Neither <code>null</code> nor empty.
   * @see #getMessageID()
   */
  @NonNull
  @Nonempty
  public final String getID ()
  {
    return getMessageID ();
  }

  @NonNull
  @Nonempty
  public final String getMessageID ()
  {
    return m_sMessageID;
  }

  @Nullable
  public final String getProfileID ()
  {
    return m_sProfileID;
  }

  @Nullable
  public final String getPModeID ()
  {
    return m_sPModeID;
  }

  @Override
  public boolean equals (final Object o)
  {
    if (o == this)
      return true;
    if (o == null || !getClass ().equals (o.getClass ()))
      return false;
    final AS4DuplicateItem rhs = (AS4DuplicateItem) o;
    // DT not contained!
    return m_sMessageID.equals (rhs.m_sMessageID) &&
           EqualsHelper.equals (m_sProfileID, rhs.m_sProfileID) &&
           EqualsHelper.equals (m_sPModeID, rhs.m_sPModeID);
  }

  @Override
  public int hashCode ()
  {
    // DT not contained!
    return new HashCodeGenerator (this).append (m_sMessageID).append (m_sProfileID).append (m_sPModeID).getHashCode ();
  }

  @Override
  public String toString ()
  {
    return new ToStringGenerator (null).append ("DT", m_aDT)
                                       .append ("MessageID", m_sMessageID)
                                       .appendIfNotNull ("ProfileID", m_sProfileID)
                                       .appendIfNotNull ("PModeID", m_sPModeID)
                                       .getToString ();
  }
}
