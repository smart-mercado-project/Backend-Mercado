package com.mercado.backend.capture.application;

import java.util.List;
import java.util.UUID;

/**
 * A request to interpret a photographed label.
 *
 * @param kind what was photographed, or null to let the server decide (shelf label or produce sign)
 * @param image optional crop of the label; without it only the text is interpreted
 * @param skuId optional scanned catalog product, used to check that the label describes it
 * @param printedBarcode optional barcode the device read in the photo of the label
 */
public record ReadLabel(
    LabelKind kind, List<RawLine> lines, LabelImage image, UUID skuId, String printedBarcode) {}
