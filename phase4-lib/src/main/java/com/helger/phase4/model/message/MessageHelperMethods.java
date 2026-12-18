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

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;

import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.w3c.dom.Node;

import com.helger.annotation.Nonempty;
import com.helger.annotation.RegEx;
import com.helger.annotation.concurrent.GuardedBy;
import com.helger.annotation.concurrent.ThreadSafe;
import com.helger.annotation.style.ReturnsMutableCopy;
import com.helger.base.concurrent.SimpleReadWriteLock;
import com.helger.base.enforce.ValueEnforcer;
import com.helger.base.log.LogEscapeHelper;
import com.helger.base.string.StringHelper;
import com.helger.cache.regex.RegExHelper;
import com.helger.collection.commons.CommonsArrayList;
import com.helger.collection.commons.CommonsHashSet;
import com.helger.collection.commons.ICommonsList;
import com.helger.collection.commons.ICommonsSet;
import com.helger.datetime.xml.XMLOffsetDateTime;
import com.helger.phase4.CAS4;
import com.helger.phase4.attachment.IAS4Attachment;
import com.helger.phase4.ebms3header.Ebms3AgreementRef;
import com.helger.phase4.ebms3header.Ebms3CollaborationInfo;
import com.helger.phase4.ebms3header.Ebms3Description;
import com.helger.phase4.ebms3header.Ebms3From;
import com.helger.phase4.ebms3header.Ebms3MessageInfo;
import com.helger.phase4.ebms3header.Ebms3MessageProperties;
import com.helger.phase4.ebms3header.Ebms3PartInfo;
import com.helger.phase4.ebms3header.Ebms3PartProperties;
import com.helger.phase4.ebms3header.Ebms3PartyId;
import com.helger.phase4.ebms3header.Ebms3PartyInfo;
import com.helger.phase4.ebms3header.Ebms3PayloadInfo;
import com.helger.phase4.ebms3header.Ebms3Property;
import com.helger.phase4.ebms3header.Ebms3Service;
import com.helger.phase4.ebms3header.Ebms3To;
import com.helger.phase4.logging.Phase4LoggerFactory;
import com.helger.phase4.marshaller.DSigReferenceMarshaller;
import com.helger.phase4.mgr.MetaAS4Manager;
import com.helger.url.protocol.EURLProtocol;
import com.helger.xml.ChildElementIterator;
import com.helger.xml.XMLHelper;
import com.helger.xml.serialize.write.XMLWriter;
import com.helger.xsds.xmldsig.ReferenceType;

/**
 * This class contains every method, static variables which are used by more than one message
 * creating classes in this package.
 *
 * @author bayerlma
 * @author Philip Helger
 */
@ThreadSafe
public final class MessageHelperMethods
{
  public static final String PART_PROPERTY_MIME_TYPE = "MimeType";
  public static final String PART_PROPERTY_CHARACTER_SET = "CharacterSet";
  public static final String PART_PROPERTY_COMPRESSION_TYPE = "CompressionType";
  public static final String PREFIX_CID = EURLProtocol.CID.getProtocol ();

  /**
   * The regular expression that any custom message ID suffix must follow.
   */
  @RegEx
  public static final String MESSAGE_ID_SUFFIX_REGEX = "^[a-zA-Z0-9\\._\\-]+$";

  // RFC 2822 section 3.2.4: dot-atom-text = 1*atext *("." 1*atext)
  private static final String RFC2822_ATEXT = "[A-Za-z0-9!#$%&'*+/=?^_`{|}~-]";
  private static final String RFC2822_DOT_ATOM_TEXT = RFC2822_ATEXT + "+(?:\\." + RFC2822_ATEXT + "+)*";
  // RFC 2822 section 3.2.1: NO-WS-CTL (as character class content) and quoted-pair
  private static final String RFC2822_NO_WS_CTL = "\\x01-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F";
  private static final String RFC2822_QUOTED_PAIR = "\\\\[\\x01-\\x09\\x0B\\x0C\\x0E-\\x7F]";
  // RFC 2822 section 3.6.4: no-fold-quote and no-fold-literal
  private static final String RFC2822_NO_FOLD_QUOTE = "\"(?:[" +
                                                      RFC2822_NO_WS_CTL +
                                                      "\\x21\\x23-\\x5B\\x5D-\\x7E]|" +
                                                      RFC2822_QUOTED_PAIR +
                                                      ")*\"";
  private static final String RFC2822_NO_FOLD_LITERAL = "\\[(?:[" +
                                                        RFC2822_NO_WS_CTL +
                                                        "\\x21-\\x5A\\x5E-\\x7E]|" +
                                                        RFC2822_QUOTED_PAIR +
                                                        ")*\\]";

  /**
   * The regular expression that an ebMS Message ID must follow. It is the <code>msg-id</code> of
   * RFC 2822 section 3.6.4 without the enclosing angle brackets and without the obsolete syntax:
   * <code>id-left "@" id-right</code>. See ebMS 3.0 Core, section 5.2.2.1.
   *
   * @since 4.8.3
   */
  @RegEx
  public static final String MESSAGE_ID_REGEX = "^(?:" +
                                                RFC2822_DOT_ATOM_TEXT +
                                                "|" +
                                                RFC2822_NO_FOLD_QUOTE +
                                                ")@(?:" +
                                                RFC2822_DOT_ATOM_TEXT +
                                                "|" +
                                                RFC2822_NO_FOLD_LITERAL +
                                                ")$";

  private static final Logger LOGGER = Phase4LoggerFactory.getLogger (MessageHelperMethods.class);

  private static final SimpleReadWriteLock RW_LOCK = new SimpleReadWriteLock ();
  @GuardedBy ("RW_LOCK")
  private static String s_sCustomMessageIDSuffix = null;

  private MessageHelperMethods ()
  {}

  @NonNull
  @Nonempty
  public static String createRandomConversationID ()
  {
    return CAS4.LIB_NAME + "@Conv" + ThreadLocalRandom.current ().nextLong ();
  }

  /**
   * @return The custom message ID suffix to be used. May be <code>null</code>.
   * @since 1.1.1
   */
  @Nullable
  public static String getCustomMessageIDSuffix ()
  {
    return RW_LOCK.readLockedGet ( () -> s_sCustomMessageIDSuffix);
  }

  /**
   * Set a custom message ID suffix to be used in {@link #createRandomMessageID()}. If a string is
   * provided, any eventually present leading dot is cut. This
   *
   * @param sSuffix
   *        The suffix to be used. May be <code>null</code>. If present it must match the
   *        {@link #MESSAGE_ID_SUFFIX_REGEX} regular expression and the resulting message IDs must
   *        match {@link #MESSAGE_ID_REGEX} (e.g. no trailing dot and no consecutive dots).
   * @since 1.1.1
   */
  public static void setCustomMessageIDSuffix (@Nullable final String sSuffix)
  {
    if (StringHelper.isNotEmpty (sSuffix))
    {
      if (!RegExHelper.stringMatchesPattern (MESSAGE_ID_SUFFIX_REGEX, sSuffix))
        throw new IllegalArgumentException ("The provided message ID suffix '" +
                                            sSuffix +
                                            "'does not matche the required regular expression " +
                                            MESSAGE_ID_SUFFIX_REGEX);
    }
    // Remove any leading dot, as this will be added in the message ID handler
    final String sRealSuffix = StringHelper.trimStart (sSuffix, '.');
    if (!isValidMessageID ("id@" + StringHelper.getConcatenatedOnDemand (CAS4.LIB_NAME, '.', sRealSuffix)))
      throw new IllegalArgumentException ("The provided message ID suffix '" +
                                          sSuffix +
                                          "' would create message IDs that are not valid RFC 2822 msg-id values");
    RW_LOCK.writeLocked ( () -> s_sCustomMessageIDSuffix = sRealSuffix);
  }

  /**
   * Create a new random AS4 Message ID. Every call results in a new unique message ID. The layout
   * of a created message ID is like this: <code>UUID@phase4[.customSuffix]</code> where
   * <code>UUID</code> is a random UID, "@phase4" is a constant, non-changeable value and
   * <code>customSuffix</code> is the optional suffix to be set via
   * {@link #setCustomMessageIDSuffix(String)}.
   *
   * @return A new random AS4 Message ID. Neither <code>null</code> nor empty.
   */
  @NonNull
  @Nonempty
  public static String createRandomMessageID ()
  {
    return UUID.randomUUID ().toString () +
           "@" +
           StringHelper.getConcatenatedOnDemand (CAS4.LIB_NAME, '.', getCustomMessageIDSuffix ());
  }

  /**
   * Check if the provided value is a valid ebMS Message ID, so if it matches
   * {@link #MESSAGE_ID_REGEX}. This applies to <code>eb:MessageId</code> and
   * <code>eb:RefToMessageId</code>. The value is not trimmed, so leading or trailing whitespaces
   * make it invalid.
   *
   * @param sMessageID
   *        The value to check. May be <code>null</code>.
   * @return <code>true</code> if the value is a valid Message ID, <code>false</code> if not.
   * @since 4.8.3
   */
  public static boolean isValidMessageID (@Nullable final String sMessageID)
  {
    return StringHelper.isNotEmpty (sMessageID) && RegExHelper.stringMatchesPattern (MESSAGE_ID_REGEX, sMessageID);
  }

  /**
   * @return A random Content-ID that adheres to RFC 822. Neither <code>null</code> nor empty.
   */
  @NonNull
  @Nonempty
  public static String createRandomContentID ()
  {
    // Content-ID according to RFC 2045, according to RFC 822
    return CAS4.LIB_NAME + "-att-" + UUID.randomUUID ().toString () + "@cid";
  }

  @NonNull
  @Nonempty
  public static String createRandomMessagingID ()
  {
    // Assign a random ID for signing
    // Data type is "xs:ID", derived from "xs:NCName"
    // --> cannot start with a number
    return CAS4.LIB_NAME + "-msg-" + UUID.randomUUID ().toString ();
  }

  @NonNull
  @Nonempty
  public static String createRandomWSUID ()
  {
    return CAS4.LIB_NAME + "-wsu-" + UUID.randomUUID ().toString ();
  }

  /**
   * Create a new message info with a UUID as message ID.
   *
   * @return Never <code>null</code>.
   */
  @NonNull
  public static Ebms3MessageInfo createEbms3MessageInfo ()
  {
    return createEbms3MessageInfo (createRandomMessageID (), null);
  }

  /**
   * Create a new message info with a UUID as message ID and a reference to the previous message.
   *
   * @param sRefToMessageID
   *        The message ID of the referenced message. May be <code>null</code>.
   * @return Never <code>null</code>.
   */
  @NonNull
  public static Ebms3MessageInfo createEbms3MessageInfo (@Nullable final String sRefToMessageID)
  {
    return createEbms3MessageInfo (createRandomMessageID (), sRefToMessageID);
  }

  /**
   * Create a new message info.
   *
   * @param sMessageID
   *        The message ID. May neither be <code>null</code> nor empty and must match
   *        {@link #MESSAGE_ID_REGEX}.
   * @param sRefToMessageID
   *        to set the reference to the previous message needed for two way exchanges. If it does
   *        not match {@link #MESSAGE_ID_REGEX}, only a warning is logged.
   * @return Never <code>null</code>.
   */
  @NonNull
  public static Ebms3MessageInfo createEbms3MessageInfo (@NonNull @Nonempty final String sMessageID,
                                                         @Nullable final String sRefToMessageID)
  {
    return createEbms3MessageInfo (sMessageID,
                                   sRefToMessageID,
                                   MetaAS4Manager.getTimestampMgr ().getCurrentDateTime ());
  }

  /**
   * Create a new message info.
   *
   * @param sMessageID
   *        The message ID. May neither be <code>null</code> nor empty and must match
   *        {@link #MESSAGE_ID_REGEX}.
   * @param sRefToMessageID
   *        to set the reference to the previous message needed for two way exchanges. If it does
   *        not match {@link #MESSAGE_ID_REGEX}, only a warning is logged.
   * @param aDateTime
   *        Date and time. May not be <code>null</code>.
   * @return Never <code>null</code>.
   * @since 0.12.0
   */
  @NonNull
  public static Ebms3MessageInfo createEbms3MessageInfo (@NonNull @Nonempty final String sMessageID,
                                                         @Nullable final String sRefToMessageID,
                                                         @NonNull final OffsetDateTime aDateTime)
  {
    ValueEnforcer.notEmpty (sMessageID, "MessageID");
    ValueEnforcer.isTrue (isValidMessageID (sMessageID),
                          () -> "The MessageID '" +
                                sMessageID +
                                "' is not a valid RFC 2822 msg-id (expected 'id-left@id-right' without angle brackets)");
    ValueEnforcer.notNull (aDateTime, "DateTime");

    // The referenced ID may stem from a received message, so it is sent unchanged
    if (StringHelper.isNotEmpty (sRefToMessageID) && !isValidMessageID (sRefToMessageID))
      LOGGER.warn ("The RefToMessageID '" +
                   LogEscapeHelper.getEscaped (sRefToMessageID) +
                   "' is not a valid RFC 2822 msg-id (expected 'id-left@id-right' without angle brackets)");

    final Ebms3MessageInfo aMessageInfo = new Ebms3MessageInfo ();

    aMessageInfo.setMessageId (sMessageID);
    if (StringHelper.isNotEmpty (sRefToMessageID))
      aMessageInfo.setRefToMessageId (sRefToMessageID);
    // ebMS Core 5.2.2.1: "It MUST be expressed as UTC. Indicating UTC in the Timestamp element by
    // including the 'Z' identifier is optional."
    aMessageInfo.setTimestamp (XMLOffsetDateTime.of (aDateTime.withOffsetSameInstant (ZoneOffset.UTC)));
    return aMessageInfo;
  }

  @NonNull
  @ReturnsMutableCopy
  public static Ebms3Description createEbms3Description (@NonNull final Locale aLocale, @NonNull final String sText)
  {
    ValueEnforcer.notNull (aLocale, "Locale");
    ValueEnforcer.notNull (sText, "Text");

    final Ebms3Description aDesc = new Ebms3Description ();
    aDesc.setLang (aLocale.getLanguage ());
    aDesc.setValue (sText);
    return aDesc;
  }

  @NonNull
  public static Ebms3Property createEbms3Property (@NonNull @Nonempty final String sName, @NonNull final String sValue)
  {
    return createEbms3Property (sName, null, sValue);
  }

  @NonNull
  public static Ebms3Property createEbms3Property (@NonNull @Nonempty final String sName,
                                                   @Nullable final String sType,
                                                   @NonNull final String sValue)
  {
    ValueEnforcer.notEmpty (sName, "Name");
    ValueEnforcer.notNull (sValue, "Value");

    final Ebms3Property aProp = new Ebms3Property ();
    aProp.setName (sName);
    aProp.setType (sType);
    aProp.setValue (sValue);
    return aProp;
  }

  @NonNull
  public static Ebms3PartyId createEbms3PartyId (@NonNull @Nonempty final String sValue)
  {
    return createEbms3PartyId (null, sValue);
  }

  @NonNull
  public static Ebms3PartyId createEbms3PartyId (@Nullable final String sType, @NonNull @Nonempty final String sValue)
  {
    ValueEnforcer.notEmpty (sValue, "Value");

    final Ebms3PartyId ret = new Ebms3PartyId ();
    ret.setType (sType);
    ret.setValue (sValue);
    return ret;
  }

  @NonNull
  public static Ebms3PartyInfo createEbms3ReversePartyInfo (@NonNull final Ebms3PartyInfo aOrigPartyInfo)
  {
    ValueEnforcer.notNull (aOrigPartyInfo, "OriginalPartyInfo");

    // Swap from and to
    return createEbms3PartyInfo (aOrigPartyInfo.getTo ().getRole (),
                                 aOrigPartyInfo.getTo ().getPartyIdAtIndex (0).getValue (),
                                 aOrigPartyInfo.getFrom ().getRole (),
                                 aOrigPartyInfo.getFrom ().getPartyIdAtIndex (0).getValue ());
  }

  @NonNull
  public static Ebms3PartyInfo createEbms3PartyInfo (@NonNull @Nonempty final String sFromRole,
                                                     @NonNull @Nonempty final String sFromPartyID,
                                                     @NonNull @Nonempty final String sToRole,
                                                     @NonNull @Nonempty final String sToPartyID)
  {
    return createEbms3PartyInfo (sFromRole, null, sFromPartyID, sToRole, null, sToPartyID);
  }

  @NonNull
  public static Ebms3PartyInfo createEbms3PartyInfo (@NonNull @Nonempty final String sFromRole,
                                                     @Nullable final String sFromPartyIDType,
                                                     @NonNull @Nonempty final String sFromPartyID,
                                                     @NonNull @Nonempty final String sToRole,
                                                     @Nullable final String sToPartyIDType,
                                                     @NonNull @Nonempty final String sToPartyID)
  {
    ValueEnforcer.notEmpty (sFromRole, "FromRole");
    ValueEnforcer.notEmpty (sFromPartyID, "FromPartyID");
    ValueEnforcer.notEmpty (sToRole, "ToRole");
    ValueEnforcer.notEmpty (sToPartyID, "ToPartyID");

    final Ebms3PartyInfo aEbms3PartyInfo = new Ebms3PartyInfo ();

    // From => Sender
    final Ebms3From aEbms3From = new Ebms3From ();
    aEbms3From.setRole (sFromRole);
    aEbms3From.addPartyId (createEbms3PartyId (sFromPartyIDType, sFromPartyID));
    aEbms3PartyInfo.setFrom (aEbms3From);

    // To => Receiver
    final Ebms3To aEbms3To = new Ebms3To ();
    aEbms3To.setRole (sToRole);
    aEbms3To.addPartyId (createEbms3PartyId (sToPartyIDType, sToPartyID));
    aEbms3PartyInfo.setTo (aEbms3To);

    return aEbms3PartyInfo;
  }

  @Nullable
  public static Ebms3MessageProperties createEbms3MessageProperties (@Nullable final Ebms3Property... aEbms3Properties)
  {
    // MessageProperties may not be empty!
    if (aEbms3Properties == null || aEbms3Properties.length == 0)
      return null;
    return createEbms3MessageProperties (new CommonsArrayList <> (aEbms3Properties));
  }

  @Nullable
  public static Ebms3MessageProperties createEbms3MessageProperties (@Nullable final List <Ebms3Property> aEbms3Properties)
  {
    // MessageProperties may not be empty!
    if (aEbms3Properties == null || aEbms3Properties.isEmpty ())
      return null;
    final Ebms3MessageProperties aEbms3MessageProperties = new Ebms3MessageProperties ();
    aEbms3MessageProperties.setProperty (aEbms3Properties);
    return aEbms3MessageProperties;
  }

  @NonNull
  public static Ebms3CollaborationInfo createEbms3CollaborationInfo (@Nullable final String sAgreementRefPMode,
                                                                     @Nullable final String sAgreementRefValue,
                                                                     @Nullable final String sAgreementTypeValue,
                                                                     @Nullable final String sServiceType,
                                                                     @NonNull @Nonempty final String sServiceValue,
                                                                     @NonNull @Nonempty final String sAction,
                                                                     @NonNull final String sConversationID)
  {
    ValueEnforcer.notEmpty (sServiceValue, "ServiceValue");
    ValueEnforcer.notEmpty (sAction, "Action");
    ValueEnforcer.notNull (sConversationID, "ConversationID");

    final Ebms3CollaborationInfo aEbms3CollaborationInfo = new Ebms3CollaborationInfo ();
    if (StringHelper.isNotEmpty (sAgreementRefValue))
    {
      final Ebms3AgreementRef aEbms3AgreementRef = new Ebms3AgreementRef ();
      if (StringHelper.isNotEmpty (sAgreementRefPMode))
        aEbms3AgreementRef.setPmode (sAgreementRefPMode);
      if (StringHelper.isNotEmpty (sAgreementTypeValue))
        aEbms3AgreementRef.setType (sAgreementTypeValue);
      aEbms3AgreementRef.setValue (sAgreementRefValue);
      aEbms3CollaborationInfo.setAgreementRef (aEbms3AgreementRef);
    }
    {
      final Ebms3Service aEbms3Service = new Ebms3Service ();
      aEbms3Service.setType (sServiceType);
      aEbms3Service.setValue (sServiceValue);
      aEbms3CollaborationInfo.setService (aEbms3Service);
    }
    aEbms3CollaborationInfo.setAction (sAction);
    aEbms3CollaborationInfo.setConversationId (sConversationID);
    return aEbms3CollaborationInfo;
  }

  @Nullable
  public static Ebms3PartInfo createEbms3PartInfo (@Nullable final IAS4Attachment aAttachment)
  {
    if (aAttachment == null)
      return null;

    final ICommonsSet <String> aUsedPropertyNames = new CommonsHashSet <> ();

    final Ebms3PartProperties aEbms3PartProperties = new Ebms3PartProperties ();
    aEbms3PartProperties.addProperty (createEbms3Property (PART_PROPERTY_MIME_TYPE,
                                                           aAttachment.getUncompressedMimeType ()));
    aUsedPropertyNames.add (PART_PROPERTY_MIME_TYPE);

    if (aAttachment.hasCharset ())
    {
      aEbms3PartProperties.addProperty (createEbms3Property (PART_PROPERTY_CHARACTER_SET,
                                                             aAttachment.getCharset ().name ()));
      aUsedPropertyNames.add (PART_PROPERTY_CHARACTER_SET);
    }
    if (aAttachment.hasCompressionMode ())
    {
      aEbms3PartProperties.addProperty (createEbms3Property (PART_PROPERTY_COMPRESSION_TYPE,
                                                             aAttachment.getCompressionMode ().getMimeTypeAsString ()));
      aUsedPropertyNames.add (PART_PROPERTY_COMPRESSION_TYPE);
    }

    // Add all custom part properties (since 0.12.0)
    for (final Map.Entry <String, String> aEntry : aAttachment.customPartProperties ().entrySet ())
      if (aUsedPropertyNames.add (aEntry.getKey ()))
        aEbms3PartProperties.addProperty (createEbms3Property (aEntry.getKey (), aEntry.getValue ()));

    final Ebms3PartInfo aEbms3PartInfo = new Ebms3PartInfo ();
    aEbms3PartInfo.setHref (PREFIX_CID + aAttachment.getId ());
    aEbms3PartInfo.setPartProperties (aEbms3PartProperties);
    return aEbms3PartInfo;
  }

  /**
   * Add payload info if attachments are present.
   *
   * @param bHasSoapPayload
   *        <code>true</code> if SOAP payload is present. This must be <code>false</code> when using
   *        MIME message layout!
   * @param aAttachments
   *        Used attachments
   * @return <code>null</code> if no attachments are present.
   */
  @Nullable
  public static Ebms3PayloadInfo createEbms3PayloadInfo (final boolean bHasSoapPayload,
                                                         @Nullable final ICommonsList <? extends IAS4Attachment> aAttachments)
  {
    final Ebms3PayloadInfo aEbms3PayloadInfo = new Ebms3PayloadInfo ();

    // Empty PayloadInfo only if sending as the body of the SOAP message
    if (bHasSoapPayload)
      aEbms3PayloadInfo.addPartInfo (new Ebms3PartInfo ());

    if (aAttachments != null)
      for (final IAS4Attachment aAttachment : aAttachments)
        aEbms3PayloadInfo.addPartInfo (createEbms3PartInfo (aAttachment));

    if (aEbms3PayloadInfo.getPartInfoCount () == 0)
    {
      // Neither payload nor attachments
      return null;
    }

    return aEbms3PayloadInfo;
  }

  /**
   * Extract all "ds:Reference" nodes from the passed SOAP document. This method search ins
   * "{soapDocument}/Envelop/Header/Security/Signature/SignedInfo".<br>
   * Note: use <code>new DSigReferenceMarshaller ().read (aRef)</code> to read the content.
   *
   * @param aSoapDocument
   *        The SOAP document to search in. May be <code>null</code>.
   * @return A non-<code>null</code> but maybe empty list of Reference nodes.
   * @see #getAllDSigReferences(Node)
   */
  @NonNull
  @ReturnsMutableCopy
  public static ICommonsList <Node> getAllDSigReferenceNodes (@Nullable final Node aSoapDocument)
  {
    final ICommonsList <Node> aDSRefs = new CommonsArrayList <> ();
    // Name is identical for SOAP 1.1 and 1.2
    Node aNext = XMLHelper.getFirstChildElementOfName (aSoapDocument, "Envelope");
    if (aNext != null)
    {
      // Name is identical for SOAP 1.1 and 1.2
      aNext = XMLHelper.getFirstChildElementOfName (aNext, "Header");
      if (aNext != null)
      {
        aNext = XMLHelper.getFirstChildElementOfName (aNext, CAS4.WSSE_NS, "Security");
        if (aNext != null)
        {
          aNext = XMLHelper.getFirstChildElementOfName (aNext, CAS4.DS_NS, "Signature");
          if (aNext != null)
          {
            aNext = XMLHelper.getFirstChildElementOfName (aNext, CAS4.DS_NS, "SignedInfo");
            if (aNext != null)
            {
              new ChildElementIterator (aNext).findAll (XMLHelper.filterElementWithNamespaceAndLocalName (CAS4.DS_NS,
                                                                                                          "Reference"),
                                                        aDSRefs::add);
            }
          }
        }
      }
    }
    return aDSRefs;
  }

  /**
   * This is the typed version of {@link #getAllDSigReferenceNodes(Node)}
   *
   * @param aSoapDocument
   *        The SOAP document to search in. May be <code>null</code>.
   * @return A non-<code>null</code> but maybe empty list of {@link ReferenceType} object.
   */
  @NonNull
  @ReturnsMutableCopy
  public static ICommonsList <ReferenceType> getAllDSigReferences (@Nullable final Node aSoapDocument)
  {
    final ICommonsList <ReferenceType> ret = new CommonsArrayList <> ();
    for (final Node aRefNode : getAllDSigReferenceNodes (aSoapDocument))
    {
      // Read XMLDsig Reference
      final ReferenceType aRefObj = new DSigReferenceMarshaller ().read (aRefNode);
      if (aRefObj == null)
      {
        LOGGER.error ("Failed to read the content of the 'Reference' node as an XMLDsig Reference object: " +
                      LogEscapeHelper.getEscaped (aRefNode.toString ()) +
                      " / " +
                      LogEscapeHelper.getEscaped (XMLWriter.getNodeAsString (aRefNode)));
        LOGGER.error ("This will most likely end in invalid non-repudiation of receipt information!");
      }
      else
      {
        // Safe to remember
        ret.add (aRefObj);
      }
    }
    return ret;
  }
}
