package ch.clubnesh.mail;

import java.util.UUID;

/** Told when a queued mail was sent or finally failed, e.g. to write the send status back to an invoice. */
public interface MailStatusListener {

	void mailFinished(String kind, UUID refId, UUID clubId, boolean sent, String error);

}
