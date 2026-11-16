# Recorded labels

One JSON file per photographed label, used by `./gradlew captureEval`. Export the OCR lines with the
app's development build; add the crop as `<name>.jpg` next to the file only with the photographer's
permission. Keep the file name `<chain>-<number>.json`.

```json
{
  "kind": "SHELF_LABEL",
  "lines": [{ "text": "R$ 4,79", "box": { "left": 90, "top": 40, "width": 140, "height": 44 } }],
  "image": "chain-1.jpg",
  "expected": { "price": "4.79", "unitPrice": "23.95", "name": "Biscoito Amanteigado Triplo",
                "brand": "Vitarella" }
}
```

`image` and every `expected` field except `price` are optional; use `"price": null` for a label
with no readable price.
