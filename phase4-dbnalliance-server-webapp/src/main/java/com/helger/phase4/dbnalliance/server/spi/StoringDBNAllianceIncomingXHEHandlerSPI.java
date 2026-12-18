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
package com.helger.phase4.dbnalliance.server.spi;

import java.io.File;
import java.util.Locale;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import com.helger.annotation.Nonempty;
import com.helger.annotation.concurrent.Immutable;
import com.helger.annotation.style.IsSPIImplementation;
import com.helger.base.io.stream.StreamHelper;
import com.helger.base.log.LogEscapeHelper;
import com.helger.collection.CollectionFind;
import com.helger.dbnalliance.xhe.DBNAllianceXHEData;
import com.helger.http.header.HttpHeaderMap;
import com.helger.io.file.FileHelper;
import com.helger.peppolid.factory.IIdentifierFactory;
import com.helger.peppolid.factory.SimpleIdentifierFactory;
import com.helger.phase4.dbnalliance.server.APConfig;
import com.helger.phase4.dbnalliance.server.storage.StorageHelper;
import com.helger.phase4.dbnalliance.servlet.IPhase4DBNAllianceIncomingXHEHandlerSPI;
import com.helger.phase4.dbnalliance.servlet.Phase4DBNAllianceIncomingXHE;
import com.helger.phase4.ebms3header.Ebms3Property;
import com.helger.phase4.ebms3header.Ebms3UserMessage;
import com.helger.phase4.error.AS4ErrorList;
import com.helger.phase4.incoming.IAS4IncomingMessageMetadata;
import com.helger.phase4.incoming.IAS4IncomingMessageState;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.model.error.EEbmsError;
import com.helger.security.certificate.CertificateHelper;

/**
 * Logging implementation of {@link IPhase4DBNAllianceIncomingXHEHandlerSPI}.
 *
 * @author Philip Helger
 */
@Immutable
@IsSPIImplementation
public class StoringDBNAllianceIncomingXHEHandlerSPI implements IPhase4DBNAllianceIncomingXHEHandlerSPI
{
  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (StoringDBNAllianceIncomingXHEHandlerSPI.class);

  public void handleIncomingXHE (@NonNull final IAS4IncomingMessageMetadata aMessageMetadata,
                                 @NonNull final HttpHeaderMap aHeaders,
                                 @NonNull final Ebms3UserMessage aUserMessage,
                                 @NonNull final Phase4DBNAllianceIncomingXHE aIncomingXHE,
                                 @NonNull final DBNAllianceXHEData aDBNAllianceXHE,
                                 @NonNull final IAS4IncomingMessageState aIncomingState,
                                 @NonNull final AS4ErrorList aProcessingErrorMessages) throws Exception
  {
    final String sMyPeppolSeatID = APConfig.getMySeatID ();
    final IIdentifierFactory aIdentifierFactory = SimpleIdentifierFactory.INSTANCE;

    // Example code snippets how to get data
    LOGGER.info ("Received a new DBNAlliance Message");
    LOGGER.info ("  C1 = " + LogEscapeHelper.getEscaped (aDBNAllianceXHE.getFromPartyAsIdentifier ().getURIEncoded ()));
    LOGGER.info ("  C2 = " +
                 LogEscapeHelper.getEscaped (CertificateHelper.getSubjectCN (aIncomingState.getSigningCertificate ())));
    LOGGER.info ("  C3 = " + sMyPeppolSeatID);
    LOGGER.info ("  C4 = " + LogEscapeHelper.getEscaped (aDBNAllianceXHE.getToPartyAsIdentifier ().getURIEncoded ()));
    LOGGER.info ("  DocType = " +
                 LogEscapeHelper.getEscaped (String.valueOf (aIdentifierFactory.parseDocumentTypeIdentifier (aUserMessage.getCollaborationInfo ()
                                                                                                                         .getAction ()))));
    LOGGER.info ("  Process = " +
                 LogEscapeHelper.getEscaped (aIdentifierFactory.createProcessIdentifier (aUserMessage.getCollaborationInfo ()
                                                                                                     .getService ()
                                                                                                     .getType (),
                                                                                         aUserMessage.getCollaborationInfo ()
                                                                                                     .getService ()
                                                                                                     .getValue ())
                                                               .getURIEncoded ()));

    // Example got that stores the data to disk
    final File aFile = StorageHelper.getStorageFile (aMessageMetadata, ".xhe");
    LOGGER.info ("Now writing XHE to '" + aFile.getAbsolutePath () + "'");

    // Stream the payload to disk, so that it is never held in memory as a whole
    if (StreamHelper.copyByteStream ()
                    .from (aIncomingXHE.getInputStream ())
                    .closeFrom (true)
                    .to (FileHelper.getBufferedOutputStream (aFile))
                    .closeTo (true)
                    .build ()
                    .isFailure ())
      throw new IllegalStateException ("Failed to write XHE to '" + aFile.getAbsolutePath () + "'");
    LOGGER.info ("Successfully wrote XHE to '" + aFile.getAbsolutePath () + "' (" + aFile.length () + " bytes)");

    // TODO This is only demo code to force an error
    // Check if any "MessageProperty" with name "MockAction" is contained
    final Ebms3Property aMockAction = aUserMessage.getMessageProperties () == null ? null
                                                                                   : CollectionFind.findFirst (aUserMessage.getMessageProperties ()
                                                                                                                           .getProperty (),
                                                                                                               x -> "MockAction".equals (x.getName ()));
    if (aMockAction != null)
    {
      // Explicitly return an Error - for testing errors
      LOGGER.info ("Found MockAction to return error with value '" +
                   LogEscapeHelper.getEscaped (aMockAction.getValue ()) +
                   "'");
      aProcessingErrorMessages.add (EEbmsError.EBMS_OTHER.errorBuilder (Locale.US)
                                                         .errorDetail ("Mock error: " + aMockAction.getValue ())
                                                         .build ());
    }
  }

  public void processAS4ResponseMessage (@NonNull final IAS4IncomingMessageMetadata aIncomingMessageMetadata,
                                         @NonNull final IAS4IncomingMessageState aIncomingState,
                                         @NonNull @Nonempty final String sResponseMessageID,
                                         final byte @Nullable [] aResponseBytes,
                                         final boolean bResponsePayloadIsAvailable)
  {
    // empty
  }
}
