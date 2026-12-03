import java.io.File;
import java.nio.file.*;
import java.security.*;
import java.util.*;

/** Runs only in the isolated CI signing job. Outputs PUBLIC metadata, never a key. */
class InspectSigningKey {
    public static void main(String[] args) {
        char[] password = System.getenv().getOrDefault("KS_PASSWORD", "").toCharArray();
        try {
            if (password.length == 0) throw new IllegalArgumentException();
            KeyStore store = KeyStore.getInstance(new File(args[0]), password);
            String privateAlias = null;
            Enumeration<String> aliases = store.aliases();
            while (aliases.hasMoreElements()) {
                String alias = aliases.nextElement();
                if (!store.isKeyEntry(alias)) continue;
                if (!(store.getKey(alias, password) instanceof PrivateKey) || privateAlias != null)
                    throw new IllegalArgumentException();
                privateAlias = alias;
            }
            if (privateAlias == null) throw new IllegalArgumentException();
            String type = store.getType().toUpperCase(Locale.ROOT);
            if (!type.equals("JKS") && !type.equals("PKCS12")) throw new IllegalArgumentException();
            String fingerprint = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(store.getCertificate(privateAlias).getEncoded()));
            Files.writeString(Paths.get(args[1]), fingerprint + "\n");
            Files.writeString(Paths.get(args[2]), type + "\n");
        } catch (Exception error) {
            System.err.println("::error::KS keystore must be JKS/PKCS12, have exactly one private key, and use KS_PASSWORD for both store and key. No secret values were logged.");
            System.exit(1);
        } finally {
            Arrays.fill(password, '\0');
        }
    }
}
