package de.atstck.kitly.service;

import de.atstck.kitly.service.mail.MailSenderProvider;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

class EmailServiceInvitationTest {

    private final MailSenderProvider provider = mock(MailSenderProvider.class);

    @Test
    void everyTemplateContainsTheLinkAndTheEscapedTenantName() {
        for (String locale : new String[]{"de_DE", "en_US"}) {
            for (String branding : new String[]{"kitly", "nim"}) {
                EmailTemplateService templates = new EmailTemplateService();
                ReflectionTestUtils.setField(templates, "defaultLocale", "de_DE");
                ReflectionTestUtils.setField(templates, "defaultBranding", "kitly");
                EmailService service = new EmailService(provider, templates);
                ReflectionTestUtils.setField(service, "frontendAppUrl", "https://app.example.com");
                String email = locale + "-" + branding + "@example.com";

                service.sendInvitationEmail(email, "test-token", "<b>{{inviteUrl}}</b>", locale, branding);

                ArgumentCaptor<String> html = ArgumentCaptor.forClass(String.class);
                verify(provider).sendHtmlMail(eq(email), eq(email),
                        eq(locale.equals("en_US") ? "You have been invited" : "Du wurdest eingeladen"),
                        html.capture());
                assertThat(html.getValue())
                        .contains("href=\"https://app.example.com/accept-invite?token=test-token\"")
                        .contains("&lt;b&gt;{{inviteUrl}}&lt;/b&gt;")
                        .doesNotContain("<b>");
            }
        }
    }
}
