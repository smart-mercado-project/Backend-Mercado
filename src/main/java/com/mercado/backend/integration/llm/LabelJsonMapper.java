package com.mercado.backend.integration.llm;

import com.mercado.backend.capture.application.LabelKind;
import com.mercado.backend.capture.application.PriceType;
import com.mercado.backend.capture.application.PriceUnit;
import com.mercado.backend.capture.application.port.InterpretedLabel;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException;
import com.mercado.backend.capture.application.port.InterpreterUnavailableException.Reason;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * Reads the model's JSON into an {@link InterpretedLabel}. Broken JSON, a wrong field type or an
 * unknown enum value makes the whole answer unusable; an amount with more than two decimals only
 * drops that amount. The core still validates every value against the OCR text.
 */
public final class LabelJsonMapper {
  private final JsonMapper json;

  public LabelJsonMapper(JsonMapper json) {
    this.json = json;
  }

  public InterpretedLabel read(String text) {
    JsonNode root;
    try {
      root = json.readTree(text);
    } catch (JacksonException broken) {
      throw invalid("The model answer is not JSON");
    }
    if (root == null || !root.isObject()) {
      throw invalid("The model answer is not a JSON object");
    }
    List<InterpretedLabel.Price> prices = new ArrayList<>();
    JsonNode priceNodes = root.path("prices");
    if (!priceNodes.isMissingNode() && !priceNodes.isNull()) {
      if (!priceNodes.isArray()) {
        throw invalid("prices is not an array");
      }
      for (JsonNode node : priceNodes) {
        BigDecimal amount = amount(node.path("amount"));
        PriceType type = enumValue(PriceType.class, node.path("type"), "price type");
        if (amount != null && type != null) {
          prices.add(new InterpretedLabel.Price(amount, type));
        }
      }
    }
    InterpretedLabel.UnitPrice unitPrice = null;
    JsonNode unitNode = root.path("unitPrice");
    if (unitNode.isObject()) {
      BigDecimal amount = amount(unitNode.path("amount"));
      PriceUnit unit = enumValue(PriceUnit.class, unitNode.path("unit"), "unit price unit");
      if (amount != null && unit != null) {
        unitPrice = new InterpretedLabel.UnitPrice(amount, unit);
      }
    }
    return new InterpretedLabel(
        bool(root.path("notALabel")),
        List.copyOf(prices),
        unitPrice,
        string(root.path("name")),
        string(root.path("brand")),
        quantity(root.path("packageQuantity")),
        string(root.path("packageUnit")),
        digits(root.path("barcode")),
        bool(root.path("multibuy")),
        enumValue(LabelKind.class, root.path("kind"), "label kind"));
  }

  private static BigDecimal amount(JsonNode node) {
    String text = scalar(node);
    if (text == null) {
      return null;
    }
    try {
      BigDecimal amount = new BigDecimal(text.strip().replace(',', '.'));
      return amount.scale() > 2 ? null : amount.setScale(2);
    } catch (NumberFormatException notANumber) {
      return null;
    }
  }

  private static BigDecimal quantity(JsonNode node) {
    String text = scalar(node);
    if (text == null) {
      return null;
    }
    try {
      return new BigDecimal(text.strip().replace(',', '.'));
    } catch (NumberFormatException notANumber) {
      return null;
    }
  }

  private static <E extends Enum<E>> E enumValue(Class<E> type, JsonNode node, String field) {
    String text = scalar(node);
    if (text == null) {
      return null;
    }
    try {
      return Enum.valueOf(type, text.strip());
    } catch (IllegalArgumentException unknown) {
      throw invalid("Unknown " + field);
    }
  }

  private static String string(JsonNode node) {
    String text = scalar(node);
    return text == null || text.isBlank() ? null : text;
  }

  private static String digits(JsonNode node) {
    String text = string(node);
    return text == null ? null : text.replaceAll("\\D", "");
  }

  private static boolean bool(JsonNode node) {
    if (node.isMissingNode() || node.isNull()) {
      return false;
    }
    if (!node.isBoolean()) {
      throw invalid("A flag is not a boolean");
    }
    return node.booleanValue();
  }

  private static String scalar(JsonNode node) {
    if (node.isMissingNode() || node.isNull()) {
      return null;
    }
    if (node.isString() || node.isNumber()) {
      return node.asString();
    }
    throw invalid("A field has the wrong type");
  }

  private static InterpreterUnavailableException invalid(String message) {
    return new InterpreterUnavailableException(Reason.INVALID_OUTPUT, message);
  }
}
