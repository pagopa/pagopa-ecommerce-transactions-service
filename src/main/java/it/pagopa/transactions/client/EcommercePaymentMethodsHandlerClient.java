package it.pagopa.transactions.client;

import it.pagopa.ecommerce.commons.documents.v2.Transaction;
import it.pagopa.ecommerce.commons.mdcutilities.LogTracingUtils;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.CalculateFeeRequestDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.CalculateFeeResponseDto;
import it.pagopa.generated.ecommerce.paymentmethodshandler.v1.api.PaymentMethodsHandlerApi;
import it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.PatchSessionRequestDto;
import it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.PaymentMethodResponseDto;
import it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.SessionPaymentMethodResponseDto;
import it.pagopa.transactions.exceptions.InvalidRequestException;
import it.pagopa.transactions.exceptions.PaymentMethodNotFoundException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

@Component
@Slf4j
public class EcommercePaymentMethodsHandlerClient {

    private final PaymentMethodsHandlerApi ecommercePaymentMethodsHandlerWebClientV1;

    @Autowired
    public EcommercePaymentMethodsHandlerClient(
            @Qualifier(
                "ecommercePaymentMethodHandlerWebClientV1"
            ) PaymentMethodsHandlerApi ecommercePaymentMethodsHandlerWebClientV1
    ) {
        this.ecommercePaymentMethodsHandlerWebClientV1 = ecommercePaymentMethodsHandlerWebClientV1;
    }

    public Mono<PaymentMethodResponseDto> getPaymentMethod(
                                                           String paymentMethodId,
                                                           String xClientId
    ) {
        String clientId = resolveSupportedClientId(xClientId);

        return ecommercePaymentMethodsHandlerWebClientV1.getPaymentMethod(paymentMethodId, clientId)
                .doOnNext(v -> logSuccess("Retrieved payment method", paymentMethodId, xClientId, null))
                .doOnError(
                        WebClientResponseException.class,
                        e -> logWebClientException(e, paymentMethodId, xClientId, null)
                )
                .onErrorMap(
                        err -> err instanceof WebClientResponseException.NotFound
                                ? new PaymentMethodNotFoundException(paymentMethodId, xClientId)
                                : new InvalidRequestException("Error while invoking getPaymentMethod")
                );
    }

    public Mono<SessionPaymentMethodResponseDto> retrieveCardData(
                                                                  String paymentMethodId,
                                                                  String orderId,
                                                                  String xClientId
    ) {
        String clientId = resolveSupportedClientId(xClientId);

        return ecommercePaymentMethodsHandlerWebClientV1.getSessionPaymentMethod(paymentMethodId, orderId, clientId)
                .doOnNext(v -> logSuccess("Retrieved session payment method", paymentMethodId, xClientId, orderId))
                .doOnError(
                        WebClientResponseException.class,
                        e -> logWebClientException(e, paymentMethodId, xClientId, orderId)
                )
                .onErrorMap(err -> new InvalidRequestException("Error while invoke method retrieve card data"));
    }

    public Mono<Void> updateSession(
                                    String paymentMethodId,
                                    String orderId,
                                    String transactionId,
                                    String xClientId
    ) {
        String clientId = resolveSupportedClientId(xClientId);

        return ecommercePaymentMethodsHandlerWebClientV1.updateSession(
                paymentMethodId,
                orderId,
                clientId,
                new PatchSessionRequestDto().transactionId(transactionId)
        )
                .doOnSuccess(v -> logSuccess("Updated session payment method", paymentMethodId, xClientId, orderId))
                .doOnError(
                        WebClientResponseException.class,
                        e -> logWebClientException(e, paymentMethodId, xClientId, orderId)
                )
                .onErrorMap(err -> new InvalidRequestException("Error while invoke method update session"));
    }

    /**
     * The payment-methods-handler only supports CHECKOUT_CART, CHECKOUT, and IO.
     * Maps WISP_REDIRECT to CHECKOUT_CART.
     */
    private String resolveSupportedClientId(String xClientId) {
        Transaction.ClientId parsedClient = Transaction.ClientId.fromString(xClientId);
        return (parsedClient == Transaction.ClientId.WISP_REDIRECT
                ? Transaction.ClientId.CHECKOUT_CART
                : parsedClient).name();
    }

    private static void logSuccess(
                                   String message,
                                   String paymentMethodId,
                                   String xClientId,
                                   String orderId
    ) {
        LogTracingUtils.loggerTracingUtils()
                .dependency(LogTracingUtils.PAYMENT_METHODS_HANDLER_DEPENDENCY)
                .success()
                .details(Map.of("payment_method_id", Objects.toString(paymentMethodId)))
                .attributes(logAttributes(xClientId, orderId))
                .logInfo(log, message);
    }

    private static void logWebClientException(
                                              WebClientResponseException e,
                                              String paymentMethodId,
                                              String xClientId,
                                              String orderId
    ) {
        LogTracingUtils.loggerTracingUtils()
                .dependency(LogTracingUtils.PAYMENT_METHODS_HANDLER_DEPENDENCY)
                .failure()
                .details(
                        Map.of(
                                "status_code",
                                Objects.toString(e.getStatusCode()),
                                "response_body",
                                e.getResponseBodyAsString(),
                                "payment_method_id",
                                Objects.toString(paymentMethodId)
                        )
                )
                .attributes(logAttributes(xClientId, orderId))
                .logError(log, e, "Got bad response from payment-methods-handler");
    }

    /**
     * Builds the log attributes common to every call towards the
     * payment-methods-handler: ctx_client_id always, ctx_authorization_request_id
     * only when the call is bound to an NPG order (orderId).
     */
    private static Map<LogTracingUtils.AttributeKeys, String> logAttributes(
                                                                            String xClientId,
                                                                            String orderId
    ) {
        Map<LogTracingUtils.AttributeKeys, String> attributes = new EnumMap<>(LogTracingUtils.AttributeKeys.class);
        attributes.put(LogTracingUtils.AttributeKeys.CTX_CLIENT_ID, Objects.toString(xClientId));
        if (orderId != null) {
            attributes.put(LogTracingUtils.AttributeKeys.CTX_AUTHORIZATION_REQUEST_ID, orderId);
        }
        return attributes;
    }
}
