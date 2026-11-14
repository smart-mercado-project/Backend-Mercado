package com.mercado.backend.capture.application.port;

import java.net.URI;

/** Where the app downloads a produce model file from. */
public interface ProduceModelFiles {
  /**
   * A link the app can download the model file of {@code version} from, without any credential.
   *
   * @throws ModelFilesUnavailableException when the store cannot provide one
   */
  URI downloadLink(String version);
}
