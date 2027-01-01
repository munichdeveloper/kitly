package de.atstck.kitly.tenant.invite.mail;

import de.atstck.kitly.service.EmailService;
import org.springframework.stereotype.Component;

/**
 * Sends invitation emails through the platform's {@link EmailService} and its configured mail provider.
 */
@Component
public class EmailServiceMailSender implements MailSender {

    private final EmailService emailService;

    public EmailServiceMailSender(EmailService emailService) {
        this.emailService = emailService;
    }

    @Override
    public void sendInvite(String email, String token, String tenantName) {
        emailService.sendInvitationEmail(email, token, tenantName);
    }
}
