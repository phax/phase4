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
package com.helger.phase4.model.message;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

import com.helger.annotation.concurrent.NotThreadSafe;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.string.StringHelper;
import com.helger.collection.commons.ICommonsList;
import com.helger.phase4.ebms3header.Ebms3Error;
import com.helger.phase4.ebms3header.Ebms3MessageInfo;
import com.helger.phase4.ebms3header.Ebms3SignalMessage;
import com.helger.phase4.model.ESoapVersion;

/**
 * AS4 error message.<br>
 * An Error does not have to be associated with a P-Mode when it is synchronously send back. Only
 * when Errors need to be send async a P-Mode is needed to find the URL where to send to. <br>
 * Errors do not need to be signed, just because problems like these can occur where a gateway
 * doesn't know how to sign.
 *
 * @author Philip Helger
 */
@NotThreadSafe
public class AS4ErrorMessage extends AbstractAS4Message <AS4ErrorMessage>
{
  private final Ebms3SignalMessage m_aSignalMessage;

  public AS4ErrorMessage (@NonNull final ESoapVersion eSoapVersion, @NonNull final Ebms3SignalMessage aSignalMessage)
  {
    super (eSoapVersion, EAS4MessageType.ERROR_MESSAGE);

    ValueEnforcer.notNull (aSignalMessage, "SignalMessage");
    m_aMessaging.addSignalMessage (aSignalMessage);

    m_aSignalMessage = aSignalMessage;

    for (final Ebms3Error aError : aSignalMessage.getError ())
      if (aError.getDescription () != null && StringHelper.isEmpty (aError.getDescription ().getValue ()))
        throw new IllegalArgumentException ("Error description may not be empty - will lead to invalid XML!");
  }

  /**
   * @return The {@link Ebms3SignalMessage} passed in the constructor. Never <code>null</code>.
   */
  @NonNull
  public final Ebms3SignalMessage getEbms3SignalMessage ()
  {
    return m_aSignalMessage;
  }

  @NonNull
  public static AS4ErrorMessage create (@NonNull final ESoapVersion eSoapVersion,
                                        @Nullable final String sRefToMessageID,
                                        @NonNull final ICommonsList <Ebms3Error> aErrorMessages)
  {
    // Creates a random message ID
    final Ebms3MessageInfo aMessageInfo = MessageHelperMethods.createEbms3MessageInfo (sRefToMessageID);
    return create (eSoapVersion, aMessageInfo, aErrorMessages);
  }

  @NonNull
  public static AS4ErrorMessage create (@NonNull final ESoapVersion eSoapVersion,
                                        @NonNull final Ebms3MessageInfo aEbms3MessageInfo,
                                        @NonNull final ICommonsList <Ebms3Error> aErrorMessages)
  {
    final Ebms3SignalMessage aSignalMessage = new Ebms3SignalMessage ();

    // Message Info
    aSignalMessage.setMessageInfo (aEbms3MessageInfo);

    // Error Message
    aSignalMessage.setError (aErrorMessages);

    return new AS4ErrorMessage (eSoapVersion, aSignalMessage);
  }
}
