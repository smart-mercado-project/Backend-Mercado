package com.mercado.backend.integration.none;

import com.mercado.backend.capture.application.port.ModelFilesUnavailableException;
import com.mercado.backend.capture.application.port.ProduceModelFiles;
import java.net.URI;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/** Used when no model store is configured: the model is described but cannot be downloaded. */
@Component
@ConditionalOnProperty(
    name = "app.capture.produce-model.store",
    havingValue = "none",
    matchIfMissing = true)
public class NoopProduceModelFiles implements ProduceModelFiles {
  @Override
  public URI downloadLink(String version) {
    throw new ModelFilesUnavailableException("no produce model store is configured");
  }
}
