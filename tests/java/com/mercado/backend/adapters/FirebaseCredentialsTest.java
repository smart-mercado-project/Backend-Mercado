package com.mercado.backend.adapters;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.mercado.backend.integration.firebase.FirebasePushNotificationSender;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import org.junit.jupiter.api.Test;

class FirebaseCredentialsTest {
  private static final String JSON = "{\"type\":\"service_account\",\"project_id\":\"demo\"}";

  @Test
  void theJsonItselfIsUsedAsIs() {
    assertThat(FirebasePushNotificationSender.credentialsJson("  " + JSON + "\n")).isEqualTo(JSON);
  }

  @Test
  void base64IsDecoded() {
    String encoded = Base64.getEncoder().encodeToString(JSON.getBytes(StandardCharsets.UTF_8));

    assertThat(FirebasePushNotificationSender.credentialsJson(encoded)).isEqualTo(JSON);
  }

  @Test
  void missingCredentialsFailWithAClearMessage() {
    assertThatThrownBy(() -> FirebasePushNotificationSender.credentialsJson(null))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("PUSH_PROVIDER=firebase");
    assertThatThrownBy(() -> FirebasePushNotificationSender.credentialsJson("   "))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("FIREBASE_CREDENTIALS_JSON");
  }

  @Test
  void aValueThatIsNeitherJsonNorBase64FailsWithoutEchoingIt() {
    assertThatThrownBy(() -> FirebasePushNotificationSender.credentialsJson("not base64 !!"))
        .isInstanceOf(IllegalStateException.class)
        .hasMessageContaining("base64")
        .hasMessageNotContaining("not base64 !!");
  }
}
