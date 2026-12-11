package it.pagopa.transactions.client.mappers;

import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.BundleDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.CalculateFeeRequestDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.CalculateFeeResponseDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.PaymentMethodStatusDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.PaymentNoticeDto;
import it.pagopa.generated.ecommerce.paymentmethods.v2.dto.TransferListItemDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.List;

@Component
@Slf4j
public class PaymentMethodsHandlerMapper {

    public it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeRequestDto toHandlerFeeRequest(
                                                                                                                 CalculateFeeRequestDto source
    ) {
        var handlerRequest = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeRequestDto();
        handlerRequest.setTouchpoint(source.getTouchpoint());
        handlerRequest.setBin(source.getBin());
        handlerRequest.setIdPspList(source.getIdPspList());
        handlerRequest.setIsAllCCP(source.getIsAllCCP());

        handlerRequest.setPaymentNotices(
                source.getPaymentNotices().stream()
                        .map(this::mapPaymentNotice)
                        .toList()
        );
        return handlerRequest;
    }

    public CalculateFeeResponseDto fromHandlerFeeResponse(
                                                          it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.CalculateFeeResponseDto source
    ) {
        var response = new CalculateFeeResponseDto();
        response.setPaymentMethodName(source.getPaymentMethodName());
        response.setPaymentMethodDescription(source.getPaymentMethodDescription());
        response.setBelowThreshold(source.getBelowThreshold());
        response.setAsset(source.getAsset());
        response.setBrandAssets(source.getBrandAssets());

        if (source.getPaymentMethodStatus() != null) {
            String statusValue = source.getPaymentMethodStatus().getValue();
            try {
                response.setPaymentMethodStatus(PaymentMethodStatusDto.fromValue(statusValue));
            } catch (IllegalArgumentException e) {
                log.warn("Unknown payment method status from handler: {}, defaulting to DISABLED", statusValue);
                response.setPaymentMethodStatus(PaymentMethodStatusDto.DISABLED);
            }
        }

        if (source.getBundles() != null) {
            List<BundleDto> bundles = source.getBundles().stream()
                    .map(this::mapBundle)
                    .toList();
            response.setBundles(bundles);
        }

        return response;
    }

    private it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.PaymentNoticeDto mapPaymentNotice(
                                                                                                         PaymentNoticeDto source
    ) {
        var notice = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.PaymentNoticeDto();
        notice.setPaymentAmount(source.getPaymentAmount());
        notice.setPrimaryCreditorInstitution(source.getPrimaryCreditorInstitution());

        notice.setTransferList(
                source.getTransferList().stream()
                        .map(this::mapTransferListItem)
                        .toList()
        );
        return notice;
    }

    private it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.TransferListItemDto mapTransferListItem(
                                                                                                               TransferListItemDto source
    ) {
        var item = new it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.TransferListItemDto();
        item.setCreditorInstitution(source.getCreditorInstitution());
        item.setDigitalStamp(source.getDigitalStamp());
        item.setTransferCategory(source.getTransferCategory());
        return item;
    }

    private BundleDto mapBundle(
                                it.pagopa.generated.ecommerce.paymentmethodshandler.v1.dto.BundleDto source
    ) {
        var bundle = new BundleDto();
        bundle.setAbi(source.getAbi());
        bundle.setBundleDescription(source.getBundleDescription());
        bundle.setBundleName(null); // missing bundleName in BundleDto source
        bundle.setIdBrokerPsp(source.getIdBrokerPsp());
        bundle.setIdBundle(source.getIdBundle());
        bundle.setIdChannel(source.getIdChannel());
        bundle.setIdPsp(source.getIdPsp());
        bundle.setOnUs(source.getOnUs());
        bundle.setPaymentMethod(source.getPaymentMethod());
        bundle.setTaxPayerFee(source.getTaxPayerFee());
        bundle.setTouchpoint(source.getTouchpoint());
        bundle.setPspBusinessName(source.getPspBusinessName());
        return bundle;
    }
}
