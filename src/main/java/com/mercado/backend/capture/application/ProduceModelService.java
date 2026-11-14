package com.mercado.backend.capture.application;

import com.mercado.backend.capture.application.port.ModelFilesUnavailableException;
import com.mercado.backend.capture.application.port.ProduceModelFiles;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Service;
import tools.jackson.databind.json.JsonMapper;

/**
 * The produce model the app should run, read once from the bundle metadata in {@code
 * capture/produce-model/}. Changing the model is a change to those two files; a malformed bundle
 * stops the application from starting.
 */
@Service
public class ProduceModelService {
  static final String MANIFEST = "capture/produce-model/manifest.json";
  static final String LABELS = "capture/produce-model/labels.json";

  /**
   * How long the app may wait before starting a download. Stores sign links for longer (GitHub:
   * about an hour); a download that has started is not cut when the link expires.
   */
  public static final Duration DOWNLOAD_LINK_VALIDITY = Duration.ofMinutes(5);

  private final ProduceModel active;
  private final ProduceModelFiles files;

  public ProduceModelService(JsonMapper json, ProduceModelFiles files) {
    this.active = ProduceModel.parse(json, read(MANIFEST), read(LABELS));
    this.files = files;
  }

  public ProduceModel active() {
    return active;
  }

  /** A credential-free link to the model file; only the active version can be downloaded. */
  public URI downloadLink(String version) {
    if (!active.version().equals(version)) {
      throw new ProduceModelNotFoundException();
    }
    try {
      return files.downloadLink(version);
    } catch (ModelFilesUnavailableException exception) {
      throw new ProduceModelUnavailableException(exception);
    }
  }

  private static String read(String path) {
    try {
      return new ClassPathResource(path).getContentAsString(StandardCharsets.UTF_8);
    } catch (IOException exception) {
      throw new UncheckedIOException("missing produce model metadata: " + path, exception);
    }
  }
}
