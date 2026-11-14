package com.mercado.backend.capture.api;

import com.mercado.backend.capture.application.InvalidLabelImageException;
import com.mercado.backend.capture.application.LabelImage;
import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.LabelReading;
import com.mercado.backend.capture.application.ProduceItemView;
import com.mercado.backend.capture.application.ProduceModel;
import com.mercado.backend.capture.application.ProduceModelService;
import com.mercado.backend.capture.application.RawLine;
import com.mercado.backend.capture.application.ReadLabel;
import com.mercado.backend.capture.application.ReadingTimings;
import com.mercado.backend.catalog.api.CatalogApiMapper;
import com.mercado.backend.common.api.Decimals;
import java.net.URI;
import java.util.Base64;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class CaptureApiMapper {
  private final CatalogApiMapper catalog;

  public ReadLabel toCommand(CaptureDtos.LabelReadingRequest request) {
    return new ReadLabel(
        "AUTO".equals(request.kind()) ? null : LabelKind.valueOf(request.kind()),
        request.lines().stream()
            .map(
                line ->
                    new RawLine(
                        line.text(),
                        line.box().left(),
                        line.box().top(),
                        line.box().width(),
                        line.box().height()))
            .toList(),
        request.image() == null ? null : image(request.image()),
        request.context() == null ? null : request.context().skuId(),
        request.printedBarcode());
  }

  public CaptureDtos.LabelReadingResponse toResponse(LabelReading reading) {
    CaptureDtos.ProductResponse product =
        reading.name() == null && reading.brand() == null && reading.packageQuantity() == null
            ? null
            : new CaptureDtos.ProductResponse(
                reading.name(),
                reading.brand(),
                reading.packageQuantity() == null
                    ? null
                    : new CaptureDtos.ContentResponse(
                        Decimals.quantity(reading.packageQuantity()), reading.packageUnit()));
    return new CaptureDtos.LabelReadingResponse(
        reading.kind().name(),
        reading.interpreter().name(),
        reading.interpreterVersion(),
        reading.confidence().name(),
        reading.prices().stream()
            .map(
                price ->
                    new CaptureDtos.PriceResponse(
                        Decimals.money(price.amount()), price.type().name(), price.selected()))
            .toList(),
        reading.unitPrice() == null
            ? null
            : new CaptureDtos.UnitPriceResponse(
                Decimals.money(reading.unitPrice().amount()), reading.unitPrice().unit().name()),
        product,
        reading.gtin(),
        reading.priceConsistency().name(),
        reading.productMatch() == null ? null : reading.productMatch().name(),
        reading.warnings().stream().map(Enum::name).toList(),
        reading.produceMatch() == null
            ? null
            : new CaptureDtos.ProduceMatchResponse(
                reading.produceMatch().slug(),
                reading.produceMatch().name(),
                reading.produceMatch().species()),
        reading.catalogProduct() == null
            ? null
            : new CaptureDtos.CatalogProductResponse(
                reading.catalogProduct().barcode(),
                reading.catalogProduct().source().name(),
                catalog.toResponse(reading.catalogProduct().sku())));
  }

  /** The stage times as a {@code Server-Timing} header: {@code rules;dur=1.2, total;dur=3.4}. */
  public String serverTiming(ReadingTimings timings) {
    return timings.millis().entrySet().stream()
        .map(
            stage ->
                stage.getKey() + ";dur=" + String.format(Locale.ROOT, "%.1f", stage.getValue()))
        .collect(Collectors.joining(", "));
  }

  private static LabelImage image(CaptureDtos.ImageRequest image) {
    try {
      return new LabelImage(image.mediaType(), Base64.getDecoder().decode(image.data()));
    } catch (IllegalArgumentException notBase64) {
      throw new InvalidLabelImageException();
    }
  }

  public CaptureDtos.ProduceModelResponse toResponse(ProduceModel model) {
    return new CaptureDtos.ProduceModelResponse(
        model.version(),
        model.sha256(),
        model.sizeBytes(),
        "/api/capture/models/produce/" + model.version() + "/download",
        model.labels(),
        model.notFoundLabel(),
        new CaptureDtos.ProduceModelInputResponse(
            model.input().name(),
            model.input().dtype(),
            model.input().shape(),
            model.input().layout(),
            model.input().resize()),
        new CaptureDtos.ProduceModelThresholdsResponse(
            model.thresholds().preselect(), model.thresholds().suggest()));
  }

  public CaptureDtos.ProduceModelDownloadResponse toDownloadResponse(URI link) {
    return new CaptureDtos.ProduceModelDownloadResponse(
        link.toString(), ProduceModelService.DOWNLOAD_LINK_VALIDITY.toSeconds());
  }

  public CaptureDtos.ProduceListResponse toResponse(List<ProduceItemView> items) {
    return new CaptureDtos.ProduceListResponse(items.stream().map(this::toResponse).toList());
  }

  CaptureDtos.ProduceItemResponse toResponse(ProduceItemView item) {
    return new CaptureDtos.ProduceItemResponse(
        item.slug(),
        item.name(),
        item.species(),
        item.aliases(),
        item.category() == null
            ? null
            : new CaptureDtos.ProduceCategoryResponse(
                item.category().slug(), item.category().name(), item.category().path()),
        item.defaultUnitCode());
  }
}
