package it.pagopa.transactions.configurations;

import io.netty.channel.ChannelOption;
import io.netty.handler.timeout.ReadTimeoutHandler;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import reactor.netty.http.client.HttpClient;

import java.util.concurrent.TimeUnit;

public final class WebClientTransport {

    private WebClientTransport() {
    }

    public static ReactorClientHttpConnector connector(
                                                       int readTimeout,
                                                       int connectionTimeout
    ) {
        return new ReactorClientHttpConnector(
                HttpClient.create()
                        .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, connectionTimeout)
                        .doOnConnected(
                                connection -> connection
                                        .addHandlerLast(new ReadTimeoutHandler(readTimeout, TimeUnit.MILLISECONDS))
                        )
                        .resolver(resolver -> resolver.ndots(1))
        );
    }
}
