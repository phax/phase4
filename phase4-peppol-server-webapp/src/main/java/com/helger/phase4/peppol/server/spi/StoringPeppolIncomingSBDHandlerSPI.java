/*
 * Copyright (C) 2020-2026 Philip Helger (www.helger.com)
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
package com.helger.phase4.peppol.server.spi;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;

import com.helger.annotation.Nonempty;
import com.helger.annotation.concurrent.Immutable;
import com.helger.annotation.style.IsSPIImplementation;
import com.helger.base.io.stream.StreamHelper;
import com.helger.base.log.LogEscapeHelper;
import com.helger.base.string.StringHelper;
import com.helger.base.string.StringParser;
import com.helger.collection.CollectionFind;
import com.helger.http.CHttp;
import com.helger.http.header.HttpHeaderMap;
import com.helger.io.file.FileHelper;
import com.helger.peppol.reporting.api.PeppolReportingItem;
import com.helger.peppol.reporting.api.PeppolReportingItemWithID;
import com.helger.peppol.reporting.api.backend.IPeppolReportingBackend;
import com.helger.peppol.reporting.api.backend.PeppolReportingBackendException;
import com.helger.peppol.sbdh.PeppolSBDHData;
import com.helger.peppolid.IParticipantIdentifier;
import com.helger.peppolid.factory.PeppolIdentifierFactory;
import com.helger.peppolid.peppol.pidscheme.EPredefinedParticipantIdentifierScheme;
import com.helger.phase4.CAS4;
import com.helger.phase4.ebms3header.Ebms3Property;
import com.helger.phase4.ebms3header.Ebms3UserMessage;
import com.helger.phase4.error.AS4ErrorList;
import com.helger.phase4.incoming.IAS4IncomingMessageMetadata;
import com.helger.phase4.incoming.IAS4IncomingMessageState;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.messaging.EAS4MessageMode;
import com.helger.phase4.model.error.EEbmsError;
import com.helger.phase4.peppol.server.APConfig;
import com.helger.phase4.peppol.server.reporting.AppReportingBackend;
import com.helger.phase4.peppol.server.storage.StorageHelper;
import com.helger.phase4.peppol.servlet.IPhase4PeppolIncomingSBDHandlerSPI;
import com.helger.phase4.peppol.servlet.Phase4PeppolIncomingSBD;
import com.helger.phase4.peppol.servlet.Phase4PeppolServletMessageProcessorSPI;
import com.helger.phase4.util.Phase4IncomingException;
import com.helger.photon.io.PhotonWorkerPool;
import com.helger.security.certificate.CertificateHelper;

/**
 * Logging implementation of {@link IPhase4PeppolIncomingSBDHandlerSPI}.
 *
 * @author Philip Helger
 */
@Immutable
@IsSPIImplementation
public class StoringPeppolIncomingSBDHandlerSPI implements IPhase4PeppolIncomingSBDHandlerSPI
{
  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (StoringPeppolIncomingSBDHandlerSPI.class);

  public void handleIncomingSBD (@NonNull final IAS4IncomingMessageMetadata aMessageMetadata,
                                 @NonNull final HttpHeaderMap aHeaders,
                                 @NonNull final Ebms3UserMessage aUserMessage,
                                 @NonNull final Phase4PeppolIncomingSBD aIncomingSBD,
                                 @NonNull final PeppolSBDHData aPeppolSBD,
                                 @NonNull final IAS4IncomingMessageState aIncomingState,
                                 @NonNull final AS4ErrorList aProcessingErrorMessages) throws Exception
  {
    final String sMyPeppolSeatID = APConfig.getMyPeppolSeatID ();

    // Example code snippets how to get data
    LOGGER.info ("Received a new Peppol Message");
    LOGGER.info ("  C1 = " + LogEscapeHelper.getEscaped (aPeppolSBD.getSenderURIEncoded ()));
    LOGGER.info ("  C2 = " +
                 LogEscapeHelper.getEscaped (CertificateHelper.getSubjectCN (aIncomingState.getSigningCertificate ())));
    LOGGER.info ("  C3 = " + sMyPeppolSeatID);
    LOGGER.info ("  C4 = " + LogEscapeHelper.getEscaped (aPeppolSBD.getReceiverURIEncoded ()));
    LOGGER.info ("  DocType = " + LogEscapeHelper.getEscaped (aPeppolSBD.getDocumentTypeURIEncoded ()));
    LOGGER.info ("  Process = " + LogEscapeHelper.getEscaped (aPeppolSBD.getProcessURIEncoded ()));
    LOGGER.info ("  CountryC1 = " + LogEscapeHelper.getEscaped (aPeppolSBD.getCountryC1 ()));

    final IParticipantIdentifier aMLSReceiver;
    if (aPeppolSBD.hasMLSToValue ())
    {
      // Explicit MLS_TO provided
      aMLSReceiver = PeppolIdentifierFactory.INSTANCE.createParticipantIdentifier (aPeppolSBD.getMLSToScheme (),
                                                                                   aPeppolSBD.getMLSToValue ());
    }
    else
    {
      // Always 0242
      final String sScheme = EPredefinedParticipantIdentifierScheme.SPIS.getISO6523Code ();
      // Take from C2 SeatID
      final String sC2SeatID = CertificateHelper.getSubjectCN (aIncomingState.getSigningCertificate ());
      aMLSReceiver = PeppolIdentifierFactory.INSTANCE.createParticipantIdentifierWithDefaultScheme (sScheme +
                                                                                                    ":" +
                                                                                                    sC2SeatID.substring (3));
    }
    if (aMLSReceiver != null)
      LOGGER.info ("  MLS Receiver = " + LogEscapeHelper.getEscaped (aMLSReceiver.getURIEncoded ()));

    // Example got that stores the data to disk
    final File aFile = StorageHelper.getStorageFile (aMessageMetadata, ".sbd");
    LOGGER.info ("Now writing SBD to '" + aFile.getAbsolutePath () + "'");

    // Stream the payload to disk, so that it is never held in memory as a whole
    if (StreamHelper.copyByteStream ()
                    .from (aIncomingSBD.getInputStream ())
                    .closeFrom (true)
                    .to (FileHelper.getBufferedOutputStream (aFile))
                    .closeTo (true)
                    .build ()
                    .isFailure ())
      throw new IllegalStateException ("Failed to write SBD to '" + aFile.getAbsolutePath () + "'");
    LOGGER.info ("Successfully wrote SBD to '" + aFile.getAbsolutePath () + "' (" + aFile.length () + " bytes)");

    {
      // TODO This is only demo code to force an error
      // Check if any "MessageProperty" with name "MockAction" is contained
      final Ebms3Property aMockAction = CollectionFind.findFirst (aUserMessage.getMessageProperties ().getProperty (),
                                                                  x -> "MockAction".equals (x.getName ()));
      if (aMockAction != null)
      {
        // Explicitly return an Error - for testing errors
        LOGGER.info ("Found MockAction to return AS4 Error with value '" +
                     LogEscapeHelper.getEscaped (aMockAction.getValue ()) +
                     "'");
        aProcessingErrorMessages.add (EEbmsError.EBMS_OTHER.errorBuilder (Locale.US)
                                                           .errorCode ("MockAction")
                                                           .errorDetail ("Mock error: " + aMockAction.getValue ())
                                                           .build ());
      }
    }

    {
      // TODO This is only demo code to force an error
      // Check if any "MessageProperty" with name "MockErrorStatusCode" is contained
      final Ebms3Property aMockError = CollectionFind.findFirst (aUserMessage.getMessageProperties ().getProperty (),
                                                                 x -> "MockErrorStatusCode".equals (x.getName ()));
      if (aMockError != null)
      {
        // Explicitly return an Error - for testing errors
        LOGGER.info ("Found MockErrorStatusCode to return error with value '" +
                     LogEscapeHelper.getEscaped (aMockError.getValue ()) +
                     "'");
        // Default to HTTP 400
        final int nStatusCode = StringParser.parseInt (aMockError.getValue (), CHttp.HTTP_BAD_REQUEST);
        throw new Phase4IncomingException ("Mock error " + aMockError.getValue ()).setHttpStatusCode (nStatusCode);
      }
    }

    // Last action in this method
    PhotonWorkerPool.getInstance ().run (CAS4.LIB_NAME + " Handle Peppol Reporting for Peppol incoming message", () -> {
      // TODO If you have a way to determine the real end user
      // of the message here, this might be a good opportunity
      // to store the data for Peppol Reporting (do this
      // asynchronously as the last activity)
      // Note: this is a separate thread so that it does not
      // block the sending of the positive receipt message

      // TODO Peppol Reporting - enable if possible to be done
      // in here
      if (false)
        try
        {
          LOGGER.info ("Creating Peppol Reporting Item and storing it");

          // TODO determine correct values for Peppol Reporting for the next three fields
          final String sC3ID = sMyPeppolSeatID;
          final String sC4CountryCode = "AT";
          final String sEndUserID = "EndUserID";

          // Create the reporting item
          final PeppolReportingItem aReportingItem = Phase4PeppolServletMessageProcessorSPI.createPeppolReportingItemForReceivedMessage (aUserMessage,
                                                                                                                                         aPeppolSBD,
                                                                                                                                         aIncomingState,
                                                                                                                                         sC3ID,
                                                                                                                                         sC4CountryCode,
                                                                                                                                         sEndUserID);
          final IPeppolReportingBackend aBackend = AppReportingBackend.getBackend ();
          if (aBackend != null)
          {
            // Use the AS4 message ID as the reporting item ID
            final String sMessageID = aUserMessage.getMessageInfo ().getMessageId ();
            final String sItemID = sMessageID.length () > PeppolReportingItemWithID.MAX_LEN_ITEM_ID ? sMessageID.substring (0,
                                                                                                                             PeppolReportingItemWithID.MAX_LEN_ITEM_ID)
                                                                                                    : sMessageID;
            aBackend.storeReportingItem (sItemID, aReportingItem);
          }
          else
            LOGGER.warn ("No Peppol Reporting backend is available. Cannot store Peppol Reporting Item");
        }
        catch (final PeppolReportingBackendException ex)
        {
          LOGGER.error ("Failed to store Peppol Reporting Item", ex);
          // TODO improve Peppol Reporting error handling
        }
    });
  }

  public void processAS4ResponseMessage (@NonNull final IAS4IncomingMessageMetadata aIncomingMessageMetadata,
                                         @NonNull final IAS4IncomingMessageState aIncomingState,
                                         @NonNull @Nonempty final String sResponseMessageID,
                                         final byte @Nullable [] aResponseBytes,
                                         final boolean bResponsePayloadIsAvailable,
                                         @NonNull final AS4ErrorList aEbmsErrorMessages)
  {
    final boolean bIsErrorMessage = aEbmsErrorMessages.isNotEmpty ();
    if (aIncomingMessageMetadata.getMode () == EAS4MessageMode.REQUEST)
      LOGGER.info ("AS4 " + (bIsErrorMessage ? "error" : "success") + " response on an inbound message");
    else
      LOGGER.info ("AS4 " + (bIsErrorMessage ? "error" : "success") + " response on an outbound message");

    if (bIsErrorMessage)
    {
      LOGGER.error ("  Response has " +
                    aEbmsErrorMessages.size () +
                    " errors: " +
                    aEbmsErrorMessages.getAllMapped (x -> LogEscapeHelper.getEscaped (StringHelper.getConcatenatedOnDemand (x.getEbmsError ()
                                                                                                                             .getDescriptionValue (),
                                                                                                                            " / ",
                                                                                                                            x.getEbmsError ()
                                                                                                                             .getErrorDetail ()))));
    }

    if (bResponsePayloadIsAvailable)
      LOGGER.info ("  Response content: " + new String (aResponseBytes, StandardCharsets.UTF_8));
  }
}
