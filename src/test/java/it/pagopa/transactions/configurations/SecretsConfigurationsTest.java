package it.pagopa.transactions.configurations;

import io.netty.handler.timeout.ReadTimeoutException;
import okhttp3.mockwebserver.MockResponse;
import okhttp3.mockwebserver.MockWebServer;
import org.junit.jupiter.api.Test;
import reactor.test.StepVerifier;

import java.time.Duration;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

class SecretsConfigurationsTest {

    @Test
    void shouldSendThePdvApiKeyAndTimeOutWhenNoResponseArrives() throws Exception {
        try (MockWebServer server = new MockWebServer()) {
            server.start();
            server.enqueue(new MockResponse().setHeadersDelay(10, TimeUnit.SECONDS));
            var pdvApi = new SecretsConfigurations()
                    .personalDataVaultApiClient("pdv-test-key", server.url("/tokenizer/v1").toString(), 500, 3000);

            StepVerifier.create(pdvApi.findPiiUsingGET("test-token"))
                    .expectErrorSatisfies(error -> assertThat(error).hasRootCauseInstanceOf(ReadTimeoutException.class))
                    .verify(Duration.ofSeconds(5));

            var request = server.takeRequest(1, TimeUnit.SECONDS);
            assertThat(request).isNotNull();
            assertThat(request.getPath()).isEqualTo("/tokenizer/v1/tokens/test-token/pii");
            assertThat(request.getHeader("x-api-key")).isEqualTo("pdv-test-key");
        }
    }
}
