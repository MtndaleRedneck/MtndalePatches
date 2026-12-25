import app.morphe.patcher.patch.PatchBundleSignature;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;

class VerifyReleaseBundle {
    public static void main(String[] args) throws Exception {
        String expected = Files.readString(Path.of(args[0])).trim();
        if (expected.isEmpty()) throw new IllegalStateException("Missing Morphe public signing key.");
        String actual = PatchBundleSignature.INSTANCE.verify(new File(args[1]));
        if (!expected.equals(actual)) throw new IllegalStateException("MPP signature missing, invalid, or not from the expected key.");
        System.out.println("Exact MPP signature verified with the repository public key.");
    }
}
