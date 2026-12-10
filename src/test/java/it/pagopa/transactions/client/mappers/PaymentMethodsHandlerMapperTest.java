package it.pagopa.transactions.client.mappers;

import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.CalculateFeeRequestDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.CalculateFeeResponseDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.PaymentNoticeDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.TransferListItemDto;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PaymentMethodsHandlerMapperTest {

    private final PaymentMethodsHandlerMapper mapper = new PaymentMethodsHandlerMapper();

    @Test
    void shouldMapPaymentNoticesCorrectly() {
        CalculateFeeRequestDto feeRequest = new CalculateFeeRequestDto()
                .addPaymentNoticesItem(
                        new PaymentNoticeDto()
                                .paymentAmount(1500L)
                                .primaryCreditorInstitution("12345678901")
                                .addTransferListItem(
                                        new TransferListItemDto()
                                                .creditorInstitution("12345678901")
                                                .digitalStamp(true)
                                                .transferCategory("TAX")
                                )
                )
                .bin("654321")
                .touchpoint("IO")
                .idPspList(List.of("psp1", "psp2"))
                .isAllCCP(true);

        /* test */
        var capturedRequest = mapper.toHandlerFeeRequest(feeRequest);

        /* asserts */
        assertThat(capturedRequest.getTouchpoint()).isEqualTo("IO");
        assertThat(capturedRequest.getBin()).isEqualTo("654321");
        assertThat(capturedRequest.getIdPspList()).containsExactly("psp1", "psp2");
        assertThat(capturedRequest.getIsAllCCP()).isTrue();
        assertThat(capturedRequest.getPaymentNotices()).hasSize(1);

        var notice = capturedRequest.getPaymentNotices().get(0);
        assertThat(notice.getPaymentAmount()).isEqualTo(1500L);
        assertThat(notice.getPrimaryCreditorInstitution()).isEqualTo("12345678901");
        assertThat(notice.getTransferList()).hasSize(1);
        assertThat(notice.getTransferList().get(0).getCreditorInstitution()).isEqualTo("12345678901");
        assertThat(notice.getTransferList().get(0).getDigitalStamp()).isTrue();
        assertThat(notice.getTransferList().get(0).getTransferCategory()).isEqualTo("TAX");
    }

    @Test
    void shouldMapFromHandlerFeeResponse() {
        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto handlerResponse = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto()
                .paymentMethodName("CARDS")
                .paymentMethodDescription("Carte di credito")
                .paymentTypeCode("CP")
                .paymentMethodStatus(
                        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto.PaymentMethodStatusEnum.ENABLED
                )
                .belowThreshold(false)
                .asset("asset-url")
                .bundles(
                        List.of(
                                new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.BundleDto()
                                        .abi("abiTest")
                                        .bundleDescription("descriptionTest")
                                        .pspBusinessName("pspBusinessNameTest")
                                        .idBrokerPsp("idBrokerPspTest")
                                        .idBundle("idBundleTest")
                                        .idChannel("idChannelTest")
                                        .idPsp("pspId")
                                        .onUs(false)
                                        .paymentMethod("CP")
                                        .taxPayerFee(100L)
                                        .touchpoint("CHECKOUT")
                        )
                );

        /* test */
        CalculateFeeResponseDto result = mapper.fromHandlerFeeResponse(handlerResponse);

        /* asserts */
        assertThat(result).isNotNull();
        // paymentMethodName is resolved by the handler and mapped as is
        assertThat(result.getPaymentMethodName()).isEqualTo("CARDS");
        assertThat(result.getPaymentMethodDescription()).isEqualTo("Carte di credito");
        assertThat(result.getAsset()).isEqualTo("asset-url");
        assertThat(result.getBundles()).hasSize(1);
        assertThat(result.getBundles().get(0).getIdPsp()).isEqualTo("pspId");
        assertThat(result.getBundles().get(0).getTaxPayerFee()).isEqualTo(100L);
        assertThat(result.getBundles().get(0).getPspBusinessName()).isEqualTo("pspBusinessNameTest");
    }

    @Test
    void shouldMapPaymentMethodNameAsIsForApmNotInNpgMapping() {
        // RBPR (Conto BancoPosta) is an APM redirect type code not present in the NPG
        // enum: the handler falls back to the localized AFM name, which must be
        // forwarded untouched rather than failing.
        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto handlerResponse = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto()
                .paymentMethodName("Conto BancoPosta")
                .paymentMethodDescription("Conto BancoPosta")
                .paymentTypeCode("RBPR")
                .paymentMethodStatus(
                        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto.PaymentMethodStatusEnum.ENABLED
                )
                .belowThreshold(false)
                .asset("asset-url")
                .bundles(
                        List.of(
                                new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.BundleDto()
                                        .idPsp("BPPIITRRXXX")
                                        .onUs(false)
                                        .paymentMethod("RBPR")
                                        .taxPayerFee(150L)
                                        .touchpoint("CHECKOUT")
                        )
                );

        /* test */
        CalculateFeeResponseDto result = mapper.fromHandlerFeeResponse(handlerResponse);

        /* asserts */
        assertThat(result).isNotNull();
        assertThat(result.getPaymentMethodName()).isEqualTo("Conto BancoPosta");
        assertThat(result.getBundles().get(0).getPaymentMethod()).isEqualTo("RBPR");
    }

    @Test
    void shouldHandleMaintenanceStatusByDefaultingToDisabled() {
        // Handler returns MAINTENANCE which has no equivalent in v2
        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto handlerResponse = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto()
                .paymentMethodName("test")
                .paymentMethodDescription("desc")
                .paymentTypeCode("CP")
                .paymentMethodStatus(
                        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto.PaymentMethodStatusEnum.MAINTENANCE
                )
                .asset("asset")
                .bundles(List.of());

        /* test */
        CalculateFeeResponseDto result = mapper.fromHandlerFeeResponse(handlerResponse);

        /* asserts */
        assertThat(result).isNotNull();
        assertThat(result.getPaymentMethodStatus())
                .isEqualTo(it.pagopa.generated.ecommerce.paymentmethods.v2.dto.PaymentMethodStatusDto.DISABLED);
    }

    @Test
    void shouldHandleNullPaymentMethodStatus() {
        // Handler returns null status
        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto handlerResponse = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto()
                .paymentMethodName("test")
                .paymentMethodDescription("desc")
                .paymentTypeCode("CP")
                .paymentMethodStatus(null)
                .asset("asset")
                .bundles(List.of());

        /* test */
        CalculateFeeResponseDto result = mapper.fromHandlerFeeResponse(handlerResponse);

        /* asserts */
        assertThat(result).isNotNull();
        assertThat(result.getPaymentMethodStatus()).isNull();
    }

    @Test
    void shouldHandleNullBundlesInResponse() {
        // Handler returns null bundles
        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto handlerResponse = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto()
                .paymentMethodName("test")
                .paymentMethodDescription("desc")
                .paymentTypeCode("CP")
                .paymentMethodStatus(
                        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto.PaymentMethodStatusEnum.ENABLED
                )
                .asset("asset")
                .bundles(null);

        /* test */
        CalculateFeeResponseDto result = mapper.fromHandlerFeeResponse(handlerResponse);

        /* asserts */
        assertThat(result).isNotNull();
        assertThat(result.getBundles()).isEmpty();
    }

    @Test
    void shouldForwardBundlePaymentMethodAsIs() {
        // The handler already returns the payment type code in the bundle paymentMethod
        // (AFM value, or the payment method type code when AFM leaves it unset): the
        // mapper must not convert it
        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto handlerResponse = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto()
                .paymentMethodName("CARDS")
                .paymentMethodDescription("desc")
                .paymentTypeCode("CP")
                .paymentMethodStatus(
                        it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto.PaymentMethodStatusEnum.ENABLED
                )
                .asset("asset")
                .bundles(
                        List.of(
                                new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.BundleDto()
                                        .idPsp("psp1")
                                        .paymentMethod("CP")
                                        .taxPayerFee(100L),
                                new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.BundleDto()
                                        .idPsp("psp2")
                                        .paymentMethod("BPAY")
                                        .taxPayerFee(50L),
                                new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.BundleDto()
                                        .idPsp("psp3")
                                        .paymentMethod("RBPR")
                                        .taxPayerFee(75L),
                                new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.BundleDto()
                                        .idPsp("psp4")
                                        .paymentMethod(null)
                                        .taxPayerFee(0L)
                        )
                );

        /* test */
        CalculateFeeResponseDto result = mapper.fromHandlerFeeResponse(handlerResponse);

        /* asserts */
        assertThat(result).isNotNull();
        assertThat(result.getBundles()).hasSize(4);
        assertThat(result.getBundles().get(0).getPaymentMethod()).isEqualTo("CP");
        assertThat(result.getBundles().get(1).getPaymentMethod()).isEqualTo("BPAY");
        assertThat(result.getBundles().get(2).getPaymentMethod()).isEqualTo("RBPR"); // APM not in NPG
        assertThat(result.getBundles().get(3).getPaymentMethod()).isNull();
    }
}
