package it.pagopa.transactions.configurations;

import it.pagopa.ecommerce.commons.client.JwtIssuerClient;
import it.pagopa.ecommerce.commons.client.WebClientTransport;
import it.pagopa.ecommerce.commons.generated.jwtissuer.v1.ApiClient;
import it.pagopa.ecommerce.commons.generated.jwtissuer.v1.api.JwtIssuerApi;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;

@Configuration
public class JWTIssuerWebClientConfig {

    @Bean(name = "jwtIssuerWebClient")
    public JwtIssuerApi jwtIssuerWebClient(
                                           @Value("${jwtissuer.uri}") String jwtIssuerWebClientUri,
                                           @Value(
                                               "${jwtissuer.readTimeout}"
                                           ) int jwtIssuerWebClientReadTimeout,
                                           @Value(
                                               "${jwtissuer.connectionTimeout}"
                                           ) int jwtIssuerWebClientConnectionTimeout,
                                           @Value(
                                               "${jwtissuer.apiKey}"
                                           ) String jwtIssuerApiKey
    ) {
        WebClient webClient = ApiClient.buildWebClientBuilder().clientConnector(
                WebClientTransport.connector(jwtIssuerWebClientReadTimeout, jwtIssuerWebClientConnectionTimeout)
        ).baseUrl(jwtIssuerWebClientUri).build();

        ApiClient apiClient = new ApiClient(webClient).setBasePath(jwtIssuerWebClientUri)
                .addDefaultHeader("x-api-key", jwtIssuerApiKey);

        return new JwtIssuerApi(apiClient);
    }

    @Bean
    public JwtIssuerClient jwtIssuerClient(
                                           JwtIssuerApi jwtIssuerApi
    ) {
        return new JwtIssuerClient(jwtIssuerApi);
    }

}
