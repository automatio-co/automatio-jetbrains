package ai.automatio.jetbrains;

import com.intellij.credentialStore.CredentialAttributes;
import com.intellij.credentialStore.CredentialAttributesKt;
import com.intellij.ide.passwordSafe.PasswordSafe;
import org.jetbrains.annotations.NotNull;
import org.jetbrains.annotations.Nullable;

/** The API key, in the password storage of the IDE. Reading it can take a moment, so not on the drawing thread. */
final class ApiKey {
    private static final CredentialAttributes PLACE = new CredentialAttributes(CredentialAttributesKt.generateServiceName("Automatio", "API key"));

    private ApiKey() {}

    static @Nullable String read() {
        String key = PasswordSafe.getInstance().getPassword(PLACE);
        return key == null || key.isBlank() ? null : key;
    }

    static void save(@NotNull String key) {
        PasswordSafe.getInstance().setPassword(PLACE, key);
    }

    static @NotNull AutomatioApi api() throws AutomatioApi.ApiException {
        String key = read();
        if (key == null) throw new AutomatioApi.ApiException("Add your API key first: Tools, Automatio, Set Automatio API Key.", 401);
        return new AutomatioApi(key);
    }
}
