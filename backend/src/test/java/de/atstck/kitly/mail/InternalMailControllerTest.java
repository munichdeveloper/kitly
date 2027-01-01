package de.atstck.kitly.mail;

import de.atstck.kitly.service.mail.MailSenderProvider;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class InternalMailControllerTest {
    private static final String KEY = "service-key-0123456789abcdef0123456789";

    private final MailSenderProvider mail = mock(MailSenderProvider.class);
    private final InternalMailController controller =
            new InternalMailController(mail, "other-key-0123456789abcdef012345678, " + KEY);

    private static InternalMailController.SendRequest request(String to, String subject, String html) {
        return new InternalMailController.SendRequest(to, "Erika Beispiel", subject, html, "Digital Small Business");
    }

    @Test void relaysRenderedMailThroughConfiguredProvider() {
        var response = controller.send(KEY, request(" kunde@example.com ", "Dein Zugang", "<p>Hallo</p>"));

        assertThat(response.getStatusCode().value()).isEqualTo(202);
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        verify(mail).sendHtmlMail("kunde@example.com", "Erika Beispiel", "Dein Zugang", "<p>Hallo</p>", "Digital Small Business");
    }

    @Test void fallsBackToAddressAsRecipientNameAndDefaultSenderName() {
        controller.send(KEY, new InternalMailController.SendRequest("kunde@example.com", " ", "Betreff", "<p>x</p>", ""));
        verify(mail).sendHtmlMail("kunde@example.com", "kunde@example.com", "Betreff", "<p>x</p>", null);
    }

    @Test void providerFailureIsReportedNotSwallowed() {
        doThrow(new RuntimeException("smtp down")).when(mail).sendHtmlMail(any(), any(), any(), any(), any());
        var response = controller.send(KEY, request("kunde@example.com", "Betreff", "<p>x</p>"));
        assertThat(response.getStatusCode().value()).isEqualTo(502);
    }

    @Test void rejectsMissingOrWrongKeys() {
        var request = request("kunde@example.com", "Betreff", "<p>x</p>");
        assertThat(controller.send(null, request).getStatusCode().value()).isEqualTo(401);
        assertThat(controller.send(KEY + "x", request).getStatusCode().value()).isEqualTo(401);
        verifyNoInteractions(mail);
    }

    @Test void rejectsInvalidRequests() {
        String[][] invalid = {
                {"keine-adresse", "Betreff", "<p>x</p>"},
                {"a@example.com, b@example.com", "Betreff", "<p>x</p>"},
                {"kunde@example.com\r\nBcc: x@example.com", "Betreff", "<p>x</p>"},
                {"kunde@example.com", "Betreff\r\nBcc: x@example.com", "<p>x</p>"},
                {"kunde@example.com", " ", "<p>x</p>"},
                {"kunde@example.com", "Betreff", ""},
                {"kunde@example.com", "Betreff", "x".repeat(InternalMailController.MAX_HTML_LENGTH + 1)},
        };
        for (String[] r : invalid) {
            assertThat(controller.send(KEY, request(r[0], r[1], r[2])).getStatusCode().value()).as(r[0] + " / " + r[1]).isEqualTo(400);
        }
        assertThat(controller.send(KEY, null).getStatusCode().value()).isEqualTo(400);
        assertThat(controller.send(KEY, new InternalMailController.SendRequest("kunde@example.com", null, "B", "<p>x</p>", "Evil\nBcc: x"))
                .getStatusCode().value()).isEqualTo(400);
        verifyNoInteractions(mail);
    }

    @Test void endpointIsAbsentWithoutStrongConfiguredKeys() {
        for (String configured : new String[]{"", " , ", "short"}) {
            var disabled = new InternalMailController(mail, configured);
            assertThat(disabled.send("short", request("kunde@example.com", "B", "<p>x</p>")).getStatusCode().value()).isEqualTo(404);
        }
        verifyNoInteractions(mail);
    }
}
