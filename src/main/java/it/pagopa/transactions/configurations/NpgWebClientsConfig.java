package it.pagopa.transactions.configurations;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.opentelemetry.api.trace.Tracer;
import it.pagopa.ecommerce.commons.client.NpgClient;
import it.pagopa.ecommerce.commons.client.WebClientTransport;
import it.pagopa.ecommerce.commons.generated.npg.v1.ApiClient;
import it.pagopa.ecommerce.commons.generated.npg.v1.api.PaymentServicesApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class NpgWebClientsConfig {

    @Bean(name = "npgWebClient")
    public PaymentServicesApi npgWebClient(
                                           @Value("${npg.uri}") String npgWebClientUri,
                                           @Value(
                                               "${npg.readTimeout}"
                                           ) int npgWebClientReadTimeout,
                                           @Value(
                                               "${npg.connectionTimeout}"
                                           ) int npgWebClientConnectionTimeout
    ) {
        WebClient webClient = ApiClient.buildWebClientBuilder().clientConnector(
                WebClientTransport.connector(npgWebClientReadTimeout, npgWebClientConnectionTimeout)
        ).baseUrl(npgWebClientUri).build();

        return new PaymentServicesApi(new ApiClient(webClient).setBasePath(npgWebClientUri));
    }

    @Bean
    public NpgClient npgClient(
                               PaymentServicesApi hostedFieldsApi,
                               Tracer tracer,
                               ObjectMapper objectMapper
    ) {
        return new NpgClient(hostedFieldsApi, tracer, objectMapper);
    }

}
