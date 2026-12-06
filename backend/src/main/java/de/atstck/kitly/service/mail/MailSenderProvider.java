package de.atstck.kitly.service.mail;

public interface MailSenderProvider {
    void sendHtmlMail(String to, String toName, String subject, String htmlContent);

    /**
     * Like {@link #sendHtmlMail(String, String, String, String)}, but with a different sender display name.
     * The sender address stays the configured one (app.email.from), so SPF/DKIM keep matching.
     */
    void sendHtmlMail(String to, String toName, String subject, String htmlContent, String fromNameOverride);

    void sendHtmlMailWithAttachment(String to, String toName, String subject, String htmlContent, String attachmentName, byte[] attachmentData, String mimeType);
}
