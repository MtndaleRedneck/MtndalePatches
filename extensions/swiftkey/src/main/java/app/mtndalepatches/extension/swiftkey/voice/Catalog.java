package app.mtndalepatches.extension.swiftkey.voice;

/** Pinned files of the model: revision, size and SHA-256. */
final class Catalog {
    private Catalog() {}

    static final class ModelFile {
        final String name, url, sha256;
        final long size;
        ModelFile(String name, String url, long size, String sha256) {
            this.name = name;
            this.url = url;
            this.size = size;
            this.sha256 = sha256;
        }
    }

    private static final ModelFile[] PARAKEET = {
        new ModelFile("encoder.int8.onnx",
                "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/c71fb9dd741f3f98f5149db796c59affd29341f3/encoder.int8.onnx",
                652282309L, "928beda4b0aeebed5f577a60d7047a798228073fc3d32782ed3e7526f5760353"),
        new ModelFile("decoder.int8.onnx",
                "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/c71fb9dd741f3f98f5149db796c59affd29341f3/decoder.int8.onnx",
                7257753L, "4d097bae3bac5c96018d5293ba39f1b657296102b142affda40378f38b020f41"),
        new ModelFile("joiner.int8.onnx",
                "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/c71fb9dd741f3f98f5149db796c59affd29341f3/joiner.int8.onnx",
                1739080L, "77a29f3e5ac7d37074e0af465391b80f314015d5b97f0f90c6c7767f1d56f428"),
        new ModelFile("tokens.txt",
                "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/c71fb9dd741f3f98f5149db796c59affd29341f3/tokens.txt",
                9384L, "ec182b70dd42113aff6c5372c75cac58c952443eb22322f57bbd7f53977d497d"),
        new ModelFile("bpe.vocab",
                "https://huggingface.co/csukuangfj/sherpa-onnx-nemo-parakeet-tdt-0.6b-v2-int8/resolve/c71fb9dd741f3f98f5149db796c59affd29341f3/bpe.vocab",
                12441L, "23286427234a08393da0a6511bbccaf8edab3dc77378279d8b129137a235dbbb"),
    };

    /** The files of a model, or null when there is no such model. */
    static ModelFile[] files(String model) {
        return "parakeet".equals(model) ? PARAKEET : null;
    }
}
