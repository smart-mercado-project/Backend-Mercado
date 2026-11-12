package com.mercado.backend.support;

import com.mercado.backend.capture.application.port.ModelFilesUnavailableException;
import com.mercado.backend.capture.application.port.ProduceModelFiles;
import java.net.URI;

/** A programmable model store: answers a fixed link, or fails when told to. */
public class FakeProduceModelFiles implements ProduceModelFiles {
  public static final String LINK = "https://files.example/produce-model.onnx?signature=test";

  private volatile boolean failing;

  public void failing(boolean failing) {
    this.failing = failing;
  }

  @Override
  public URI downloadLink(String version) {
    if (failing) {
      throw new ModelFilesUnavailableException("the fake store is down");
    }
    return URI.create(LINK);
  }
}
