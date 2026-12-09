package it.pagopa.transactions.commands.handlers.v2;

import it.pagopa.ecommerce.commons.client.QueueAsyncClient;
import it.pagopa.ecommerce.commons.documents.BaseTransactionEvent;
import it.pagopa.ecommerce.commons.documents.v2.TransactionAuthorizationRequestData;
import it.pagopa.ecommerce.commons.documents.v2.TransactionClosureData;
import it.pagopa.ecommerce.commons.documents.v2.TransactionClosureSyntheticEvent;
import it.pagopa.ecommerce.commons.documents.v2.authorization.WalletInfo;
import it.pagopa.ecommerce.commons.domain.v2.TransactionClosed;
import it.pagopa.ecommerce.commons.domain.v2.TransactionEventCode;
import it.pagopa.ecommerce.commons.domain.v2.TransactionWithClosureError;
import it.pagopa.ecommerce.commons.domain.v2.TransactionWithClosureRequested;
import it.pagopa.ecommerce.commons.domain.v2.pojos.BaseTransaction;
import it.pagopa.ecommerce.commons.domain.v2.pojos.BaseTransactionWithPaymentToken;
import it.pagopa.ecommerce.commons.domain.v2.pojos.BaseTransactionWithRequestedAuthorization;
import it.pagopa.ecommerce.commons.generated.server.model.TransactionStatusDto;
import it.pagopa.ecommerce.commons.mdcutilities.LogTracingUtils;
import it.pagopa.ecommerce.commons.queues.QueueEvent;
import it.pagopa.ecommerce.commons.queues.TracingUtils;
import it.pagopa.ecommerce.commons.utils.UpdateTransactionStatusTracerUtils;
import it.pagopa.generated.transactions.server.model.AddUserReceiptRequestDto;
import it.pagopa.generated.transactions.server.model.AddUserReceiptRequestPaymentsInnerDto;
import it.pagopa.transactions.commands.TransactionAddUserReceiptCommand;
import it.pagopa.transactions.commands.handlers.TransactionRequestUserReceiptHandlerCommon;
import it.pagopa.transactions.exceptions.ConflictStatusException;
import it.pagopa.transactions.exceptions.InvalidRequestException;
import it.pagopa.transactions.exceptions.ProcessingErrorException;
import it.pagopa.transactions.repositories.TransactionsEventStoreRepository;
import it.pagopa.transactions.utils.TransactionsUtils;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Mono;
import reactor.function.TupleUtils;
import reactor.util.function.Tuples;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

@Component(TransactionRequestUserReceiptHandler.QUALIFIER_NAME)
@Slf4j
public class TransactionRequestUserReceiptHandler extends TransactionRequestUserReceiptHandlerCommon {

    public static final String QUALIFIER_NAME = "transactionRequestUserReceiptHandlerV2";

    private final TransactionsEventStoreRepository<it.pagopa.ecommerce.commons.documents.v2.TransactionUserReceiptData> userReceiptAddedEventRepository;

    private final TransactionsEventStoreRepository<it.pagopa.ecommerce.commons.documents.v2.TransactionClosureData> closureSyntheticEventRepository;

    private final UpdateTransactionStatusTracerUtils updateTransactionStatusTracerUtils;

    @Autowired
    public TransactionRequestUserReceiptHandler(
            TransactionsEventStoreRepository<it.pagopa.ecommerce.commons.documents.v2.TransactionUserReceiptData> userReceiptAddedEventRepository,
            TransactionsEventStoreRepository<it.pagopa.ecommerce.commons.documents.v2.TransactionClosureData> closureSyntheticEventRepository,
            TransactionsUtils transactionsUtils,
            @Qualifier(
                "transactionNotificationRequestedQueueAsyncClientV2"
            ) QueueAsyncClient transactionNotificationRequestedQueueAsyncClient,
            @Value("${azurestorage.queues.transientQueues.ttlSeconds}") int transientQueuesTTLSeconds,
            TracingUtils tracingUtils,
            @Value(
                "${ecommerce.send-payment-result-for-tx-expired.enabled}"
            ) boolean sendPaymentResultForTxExpiredEnabled,
            UpdateTransactionStatusTracerUtils updateTransactionStatusTracerUtils
    ) {
        super(
                tracingUtils,
                transactionsUtils,
                transientQueuesTTLSeconds,
                transactionNotificationRequestedQueueAsyncClient,
                sendPaymentResultForTxExpiredEnabled
        );
        this.userReceiptAddedEventRepository = userReceiptAddedEventRepository;
        this.closureSyntheticEventRepository = closureSyntheticEventRepository;
        this.updateTransactionStatusTracerUtils = updateTransactionStatusTracerUtils;
    }

    /**
     * This method checks whether a transaction is eligible to be closed after
     * receiving a "send payment" result.
     * <p>
     * Valid transaction states include:
     * <ul>
     * <li><b>CLOSED</b> with an OK outcome;</li>
     * <li><b>CLOSURE_REQUESTED</b> if it has been authorized;</li>
     * <li><b>CLOSURE_ERROR</b> if it was previously in <b>CLOSURE_REQUESTED</b> and
     * authorized;</li>
     * </ul>
     * </p>
     *
     * @param transaction the transaction to be checked
     * @return true if the transaction can be closed; false otherwise
     */
    private boolean isTransactionStatusValid(BaseTransaction transaction) {

        return switch (transaction) {
            case TransactionClosed t -> TransactionClosureData.Outcome.OK
                    .equals(
                            t.getTransactionClosureData().getResponseOutcome()
                    );
            case TransactionWithClosureRequested t -> t.wasTransactionAuthorized();
            case TransactionWithClosureError t -> isTransactionStatusValid(t.getTransactionAtPreviousState());
            default -> false;
        };
    }

    @Override
    public Mono<BaseTransactionEvent<?>> handle(TransactionAddUserReceiptCommand command) {
        Mono<it.pagopa.ecommerce.commons.domain.v2.pojos.BaseTransaction> transaction = transactionsUtils
                .reduceV2Events(
                        command.getEvents()
                );

        Mono<it.pagopa.ecommerce.commons.domain.v2.TransactionClosed> alreadyProcessedError = transaction
                .flatMap(
                        t -> !(t instanceof BaseTransactionWithRequestedAuthorization) ? Mono.just(t)
                                .cast(it.pagopa.ecommerce.commons.domain.v2.pojos.BaseTransactionWithPaymentToken.class)
                                .doOnNext(
                                        tx -> LogTracingUtils.loggerTracingUtils()
                                                .failure()
                                                .details(
                                                        Map.of(
                                                                "transaction_state",
                                                                tx.getStatus().getValue()
                                                        )
                                                )
                                                .logWarn(log, "Requesting closure status update for transaction")
                                )
                                .flatMap(
                                        tx -> Mono.error(
                                                new ProcessingErrorException(
                                                        "Error processing sendPaymentResult for transaction "
                                                                + tx.getTransactionId().value()
                                                                + " in status " + tx.getStatus()
                                                )
                                        )
                                )
                                : Mono.just(t)
                                        .cast(
                                                it.pagopa.ecommerce.commons.domain.v2.pojos.BaseTransactionWithRequestedAuthorization.class
                                        )
                                        .doOnNext(
                                                tx -> LogTracingUtils.loggerTracingUtils()
                                                        .failure()
                                                        .details(
                                                                Map.of(
                                                                        "transaction_state",
                                                                        tx.getStatus().getValue(),
                                                                        "nodo_closure_outcome",
                                                                        tx instanceof it.pagopa.ecommerce.commons.domain.v2.TransactionClosed transactionClosed
                                                                                ? transactionClosed
                                                                                        .getTransactionClosureData()
                                                                                        .getResponseOutcome().toString()
                                                                                : "N/A"
                                                                )
                                                        )
                                                        .logWarn(
                                                                log,
                                                                "Requesting closure status update for transaction"
                                                        )
                                        )
                                        .flatMap(
                                                tx -> validateAndHandleTransactionClosure(
                                                        tx,
                                                        command.getData().addUserReceiptRequest()
                                                                .getOutcome()
                                                                .getValue()
                                                )
                                        )
                );
        return transaction
                .map(
                        tx -> tx instanceof it.pagopa.ecommerce.commons.domain.v2.TransactionExpired txExpired
                                && sendPaymentResultForTxExpiredEnabled ? txExpired.getTransactionAtPreviousState() : tx
                )
                .filter(this::isTransactionStatusValid)
                .switchIfEmpty(alreadyProcessedError)
                .cast(BaseTransactionWithPaymentToken.class)
                .filterWhen(tx -> {
                    Set<String> eCommercePaymentTokens = tx.getPaymentNotices().stream()
                            .map(p -> p.paymentToken().value()).collect(Collectors.toSet());
                    Set<String> addUserReceiptRequestPaymentTokens = command.getData().addUserReceiptRequest()
                            .getPayments().stream().map(AddUserReceiptRequestPaymentsInnerDto::getPaymentToken)
                            .collect(Collectors.toSet());
                    boolean isOk = eCommercePaymentTokens.size() == addUserReceiptRequestPaymentTokens.size()
                            && eCommercePaymentTokens.containsAll(addUserReceiptRequestPaymentTokens);
                    if (!isOk) {
                        Optional<TransactionAuthorizationRequestData> optTxWithData = getTransactionAuthorizationRequestData(
                                tx
                        );
                        Optional<WalletInfo> walletInfo = transactionsUtils.walletInfo(tx);
                        return Mono.error(
                                new InvalidRequestException(
                                        "eCommerce and Nodo payment tokens mismatch detected!%ntransactionId: %s,%neCommerce payment tokens: %s%nNodo send payment result payment tokens: %s"
                                                .formatted(
                                                        tx.getTransactionId().value(),
                                                        eCommercePaymentTokens,
                                                        addUserReceiptRequestPaymentTokens
                                                ),
                                        tx.getTransactionId(),
                                        optTxWithData.map(TransactionAuthorizationRequestData::getPspId).orElse(null),
                                        optTxWithData.map(TransactionAuthorizationRequestData::getPaymentTypeCode)
                                                .orElse(null),
                                        tx.getClientId().name(),
                                        walletInfo.isPresent(),
                                        new UpdateTransactionStatusTracerUtils.GatewayOutcomeResult(
                                                command.getData().addUserReceiptRequest().getOutcome().getValue(),
                                                Optional.empty()
                                        ),
                                        walletInfo.map(WalletInfo::getOnboardingType)
                                                .orElse(WalletInfo.OnboardingType.STANDARD_ONBOARDING)
                                )
                        );
                    }
                    return Mono.just(true);
                })
                .flatMap(t -> {
                    if (t.getStatus() != TransactionStatusDto.CLOSED) {
                        TransactionClosureSyntheticEvent transactionClosureSyntheticEvent = new TransactionClosureSyntheticEvent(
                                t.getTransactionId().value()
                        );
                        List<BaseTransactionEvent<?>> events = (List<BaseTransactionEvent<?>>) command.getEvents();
                        events.addLast(transactionClosureSyntheticEvent);
                        return closureSyntheticEventRepository.insert(transactionClosureSyntheticEvent)
                                .doOnNext(
                                        v -> LogTracingUtils.loggerTracingUtils()
                                                .success()
                                                .dependency(LogTracingUtils.MONGO_DEPENDENCY)
                                                .attributes(
                                                        Map.of(
                                                                LogTracingUtils.AttributeKeys.CTX_EVENT_CODE,
                                                                v.getEventCode()
                                                        )
                                                )
                                                .details(
                                                        Map.of(
                                                                "close_payment_outcome",
                                                                v.getData().getResponseOutcome().toString()
                                                        )
                                                )
                                                .logInfo(log, "Saved domain event")
                                )
                                .then(
                                        transactionsUtils
                                                .reduceV2Events(
                                                        events
                                                )
                                );
                    }
                    return Mono.just(t);
                })
                .cast(it.pagopa.ecommerce.commons.domain.v2.TransactionClosed.class)
                .map(tx -> {
                    AddUserReceiptRequestDto addUserReceiptRequestDto = command.getData().addUserReceiptRequest();
                    String language = "it-IT"; // FIXME: Add language to AuthorizationRequestData
                    return Tuples.of(
                            new it.pagopa.ecommerce.commons.documents.v2.TransactionUserReceiptRequestedEvent(
                                    command.getData().transactionId().value(),
                                    new it.pagopa.ecommerce.commons.documents.v2.TransactionUserReceiptData(
                                            requestOutcomeToReceiptOutcome(
                                                    command.getData().addUserReceiptRequest().getOutcome()
                                            ),
                                            language,
                                            addUserReceiptRequestDto.getPaymentDate().toZonedDateTime().toString()
                                    )
                            ),
                            tx
                    );
                }).flatMap(
                        TupleUtils.function(
                                (
                                 event,
                                 transactionClosed
                                ) -> userReceiptAddedEventRepository.insert(event)
                                        .doOnNext(e -> {
                                            LogTracingUtils.loggerTracingUtils()
                                                    .success()
                                                    .dependency(LogTracingUtils.MONGO_DEPENDENCY)
                                                    .attributes(
                                                            Map.of(
                                                                    LogTracingUtils.AttributeKeys.CTX_EVENT_CODE,
                                                                    e.getEventCode()
                                                            )
                                                    )
                                                    .details(
                                                            Map.of(
                                                                    "send_payment_result_outcome",
                                                                    e.getData().getResponseOutcome().toString()
                                                            )
                                                    )
                                                    .logInfo(log, "Saved domain event");
                                        })
                                        .doOnError(
                                                e -> LogTracingUtils.loggerTracingUtils()
                                                        .failure()
                                                        .dependency(LogTracingUtils.MONGO_DEPENDENCY)
                                                        .attributes(
                                                                Map.of(
                                                                        LogTracingUtils.AttributeKeys.CTX_EVENT_CODE,
                                                                        TransactionEventCode.TRANSACTION_USER_RECEIPT_REQUESTED_EVENT
                                                                                .toString()
                                                                )
                                                        )
                                                        .logError(log, e, "Error on save domain event")
                                        )
                                        .flatMap(
                                                userReceiptEvent -> tracingUtils.traceMono(
                                                        this.getClass().getSimpleName(),
                                                        tracingInfo -> transactionNotificationRequestedQueueAsyncClient
                                                                .sendMessageWithResponse(
                                                                        new QueueEvent<>(userReceiptEvent, tracingInfo),
                                                                        Duration.ZERO,
                                                                        Duration.ofSeconds(transientQueuesTTLSeconds)
                                                                )
                                                )
                                                        .doOnNext(
                                                                queueResponse -> {
                                                                    LogTracingUtils.loggerTracingUtils()
                                                                            .success()
                                                                            .dependency(
                                                                                    LogTracingUtils.STORAGE_QUEUE_DEPENDENCY
                                                                            )
                                                                            .attributes(
                                                                                    Map.of(
                                                                                            LogTracingUtils.AttributeKeys.CTX_EVENT_CODE,
                                                                                            event.getEventCode()
                                                                                    )
                                                                            )
                                                                            .details(
                                                                                    Map.of(
                                                                                            "send_reason",
                                                                                            "New add user receipt event",
                                                                                            "visibility_timeout",
                                                                                            Duration.ZERO.toString(),
                                                                                            "ttl",
                                                                                            Duration.ofSeconds(
                                                                                                    transientQueuesTTLSeconds
                                                                                            ).toString()
                                                                                    )
                                                                            )
                                                                            .logInfo(
                                                                                    log,
                                                                                    "Event successfully sent to queue"
                                                                            );
                                                                    Optional<WalletInfo> walletInfo = transactionsUtils
                                                                            .walletInfo(transactionClosed);
                                                                    updateTransactionStatusTracerUtils
                                                                            .traceStatusUpdateOperation(
                                                                                    new UpdateTransactionStatusTracerUtils.SendPaymentResultNodoStatusUpdate(
                                                                                            UpdateTransactionStatusTracerUtils.UpdateTransactionStatusOutcome.OK,

                                                                                            transactionClosed
                                                                                                    .getTransactionAuthorizationRequestData()
                                                                                                    .getPspId(),

                                                                                            transactionClosed
                                                                                                    .getTransactionAuthorizationRequestData()
                                                                                                    .getPaymentTypeCode(),
                                                                                            transactionClosed
                                                                                                    .getClientId(),
                                                                                            walletInfo.isPresent(),
                                                                                            new UpdateTransactionStatusTracerUtils.GatewayOutcomeResult(
                                                                                                    command.getData()
                                                                                                            .addUserReceiptRequest()
                                                                                                            .getOutcome()
                                                                                                            .getValue(),
                                                                                                    Optional.empty()
                                                                                            ),
                                                                                            walletInfo.map(
                                                                                                    WalletInfo::getOnboardingType
                                                                                            ).map(
                                                                                                    it -> UpdateTransactionStatusTracerUtils.WalletOnboardingType
                                                                                                            .valueOf(
                                                                                                                    it.name()
                                                                                                            )
                                                                                            ).orElse(
                                                                                                    UpdateTransactionStatusTracerUtils.WalletOnboardingType.STANDARD_ONBOARDING
                                                                                            )
                                                                                    )
                                                                            );
                                                                }
                                                        )
                                                        .doOnError(
                                                                e -> LogTracingUtils.loggerTracingUtils()
                                                                        .failure()
                                                                        .dependency(
                                                                                LogTracingUtils.STORAGE_QUEUE_DEPENDENCY
                                                                        )
                                                                        .attributes(
                                                                                Map.of(
                                                                                        LogTracingUtils.AttributeKeys.CTX_EVENT_CODE,
                                                                                        TransactionEventCode.TRANSACTION_USER_RECEIPT_REQUESTED_EVENT
                                                                                                .toString()
                                                                                )
                                                                        )
                                                                        .logError(
                                                                                log,
                                                                                e,
                                                                                "Error on queueing domain event"
                                                                        )
                                                        )
                                                        .thenReturn(userReceiptEvent)
                                        )
                        )
                );

    }

    private Optional<TransactionAuthorizationRequestData> getTransactionAuthorizationRequestData(BaseTransactionWithPaymentToken tx) {
        return Optional.of(tx)
                .flatMap(t ->
                        switch (t) {
                            case BaseTransactionWithRequestedAuthorization transaction ->
                                    Optional.of(transaction.getTransactionAuthorizationRequestData());
                            case TransactionWithClosureError transaction -> transaction.transactionAtPreviousState()
                                    .flatMap(trx -> trx.fold(
                                            l -> Optional.empty(),
                                            r -> Optional.of(r.getTransactionAuthorizationRequestData())
                                    ));
                            default -> Optional.empty();
                        }
                );
    }

    private Mono<TransactionClosed> validateAndHandleTransactionClosure(
                                                                        BaseTransactionWithRequestedAuthorization tx,
                                                                        String outcome
    ) {
        Optional<WalletInfo> walletInfo = transactionsUtils.walletInfo(tx);
        return Mono.error(
                new ConflictStatusException(
                        tx.getTransactionId(),
                        tx.getTransactionAuthorizationRequestData()
                                .getPspId(),
                        tx.getTransactionAuthorizationRequestData()
                                .getPaymentTypeCode(),
                        tx.getClientId().name(),
                        walletInfo.isPresent(),
                        new UpdateTransactionStatusTracerUtils.GatewayOutcomeResult(
                                outcome,
                                Optional.empty()
                        ),
                        walletInfo.map(WalletInfo::getOnboardingType)
                                .orElse(WalletInfo.OnboardingType.STANDARD_ONBOARDING)
                )
        );
    }

    private static it.pagopa.ecommerce.commons.documents.v2.TransactionUserReceiptData.Outcome requestOutcomeToReceiptOutcome(
                                                                                                                              AddUserReceiptRequestDto.OutcomeEnum requestOutcome
    ) {
        return switch (requestOutcome) {
            case OK -> it.pagopa.ecommerce.commons.documents.v2.TransactionUserReceiptData.Outcome.OK;
            case KO -> it.pagopa.ecommerce.commons.documents.v2.TransactionUserReceiptData.Outcome.KO;
        };
    }
}
