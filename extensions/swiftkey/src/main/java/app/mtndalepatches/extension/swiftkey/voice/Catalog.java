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

    /** NVIDIA's later English model. */
    private static final ModelFile[] UNIFIED = {
        new ModelFile("encoder.int8.onnx",
                "https://huggingface.co/csukuangfj2/sherpa-onnx-nemo-parakeet-unified-en-0.6b-int8-non-streaming/resolve/8a99bd99ad2c56dae89215b4523bfa090521a173/encoder.int8.onnx",
                42573649L, "8bc29bba33af21aabbfb181a1e256bf70af9e0865294653b6beb2623bb711e4c"),
        new ModelFile("encoder.int8.weights",
                "https://huggingface.co/csukuangfj2/sherpa-onnx-nemo-parakeet-unified-en-0.6b-int8-non-streaming/resolve/8a99bd99ad2c56dae89215b4523bfa090521a173/encoder.int8.weights",
                611491584L, "f1cf4caab697aaa20988a590f8c85f9ad9f45858f5f80a5715e1aed758198523"),
        new ModelFile("decoder.int8.onnx",
                "https://huggingface.co/csukuangfj2/sherpa-onnx-nemo-parakeet-unified-en-0.6b-int8-non-streaming/resolve/8a99bd99ad2c56dae89215b4523bfa090521a173/decoder.int8.onnx",
                7257753L, "a5e223392c90e75f8144cdb5eb95af7625db389e39edef2bd1a9c872b3298fe6"),
        new ModelFile("joiner.int8.onnx",
                "https://huggingface.co/csukuangfj2/sherpa-onnx-nemo-parakeet-unified-en-0.6b-int8-non-streaming/resolve/8a99bd99ad2c56dae89215b4523bfa090521a173/joiner.int8.onnx",
                1735860L, "869f43f7d24595c55581ad3bf249a935fb8a71389fbdaa7504b9f46f93140f8a"),
        new ModelFile("tokens.txt",
                "https://huggingface.co/csukuangfj2/sherpa-onnx-nemo-parakeet-unified-en-0.6b-int8-non-streaming/resolve/8a99bd99ad2c56dae89215b4523bfa090521a173/tokens.txt",
                8952L, "dc0b4584ab2e4ddbf888425c076c61b736e7356a015250db7d307e6f1a8188ff"),
    };

    /** Moondream's further training of NVIDIA's multilingual v3. */
    private static final ModelFile[] ULTRA = {
        new ModelFile("encoder.int8.onnx",
                "https://huggingface.co/leogaudin/sherpa-onnx-nemo-parakeet-ultra-int8/resolve/f7bc472677ff70be95cdb0ef9df509fee6f5ec0b/encoder.int8.onnx",
                652282340L, "8bd3b8dc07056def6dfd19910e9f90c9e1a4e7e20901f58bdfe2a570a8081a2a"),
        new ModelFile("decoder.int8.onnx",
                "https://huggingface.co/leogaudin/sherpa-onnx-nemo-parakeet-ultra-int8/resolve/f7bc472677ff70be95cdb0ef9df509fee6f5ec0b/decoder.int8.onnx",
                11845275L, "94373c6405c8149d1c9d1e9862514e0e3e88dab1c7de18fac9d5df9c6ba5efdd"),
        new ModelFile("joiner.int8.onnx",
                "https://huggingface.co/leogaudin/sherpa-onnx-nemo-parakeet-ultra-int8/resolve/f7bc472677ff70be95cdb0ef9df509fee6f5ec0b/joiner.int8.onnx",
                6355277L, "8a71aaccfdba3d451775507a889afd2257d2e754463fd81095a8c8f290f924c2"),
        new ModelFile("tokens.txt",
                "https://huggingface.co/leogaudin/sherpa-onnx-nemo-parakeet-ultra-int8/resolve/f7bc472677ff70be95cdb0ef9df509fee6f5ec0b/tokens.txt",
                93939L, "d58544679ea4bc6ac563d1f545eb7d474bd6cfa467f0a6e2c1dc1c7d37e3c35d"),
    };

    /** The first is the default. */
    static final String[] MODELS = {"parakeet", "parakeet-unified", "parakeet-ultra"};

    /** The files of a model, or null when there is no such model. */
    static ModelFile[] files(String model) {
        if (MODELS[0].equals(model)) return PARAKEET;
        if (MODELS[1].equals(model)) return UNIFIED;
        return MODELS[2].equals(model) ? ULTRA : null;
    }

    static String title(String model) {
        return MODELS[1].equals(model) ? "Parakeet Unified" : MODELS[2].equals(model) ? "Parakeet Ultra" : "Parakeet";
    }
}
