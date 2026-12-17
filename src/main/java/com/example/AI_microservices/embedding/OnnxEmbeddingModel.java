package com.example.AI_microservices.embedding;

import ai.djl.huggingface.tokenizers.Encoding;
import ai.djl.huggingface.tokenizers.HuggingFaceTokenizer;
import ai.onnxruntime.OnnxTensor;
import ai.onnxruntime.OnnxValue;
import ai.onnxruntime.OrtEnvironment;
import ai.onnxruntime.OrtException;
import ai.onnxruntime.OrtSession;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.AbstractEmbeddingModel;
import org.springframework.ai.embedding.Embedding;
import org.springframework.ai.embedding.EmbeddingRequest;
import org.springframework.ai.embedding.EmbeddingResponse;
import org.springframework.core.io.Resource;

import java.io.IOException;
import java.io.InputStream;
import java.nio.FloatBuffer;
import java.nio.LongBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Minimal local embedding model: HuggingFace tokenizer + ONNX Runtime executing
 * all-MiniLM-L6-v2 (mean pooling followed by L2 normalization).
 *
 * <p>This intentionally avoids heavy ML engines - only ONNX Runtime and the tokenizer
 * JNI library are needed, which keeps the container small enough for a 512 MB instance.
 * The ONNX model may be a classpath resource, a local file, or an HTTP(S) URL; remote
 * models are downloaded once into the configured cache directory.</p>
 */
public class OnnxEmbeddingModel extends AbstractEmbeddingModel {

    private static final Logger log = LoggerFactory.getLogger(OnnxEmbeddingModel.class);
    private static final String DEFAULT_OUTPUT_NAME = "last_hidden_state";

    private final OrtEnvironment environment;
    private final OrtSession session;
    private final HuggingFaceTokenizer tokenizer;
    private final String outputName;
    private final Set<String> inputNames;

    public OnnxEmbeddingModel(Resource tokenizerResource,
                              Resource modelResource,
                              String cacheDirectory,
                              int maxLength) throws IOException, OrtException {

        Path cacheDir = cacheDirectory == null || cacheDirectory.isBlank()
                ? null
                : Path.of(cacheDirectory).toAbsolutePath().normalize();
        if (cacheDir != null) {
            Files.createDirectories(cacheDir);
        }

        this.environment = OrtEnvironment.getEnvironment();
        this.tokenizer = loadTokenizer(tokenizerResource, cacheDir, maxLength);

        byte[] modelBytes = readResource(modelResource, cacheDir);
        OrtSession.SessionOptions options = new OrtSession.SessionOptions();
        options.setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT);
        options.setIntraOpNumThreads(Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
        this.session = environment.createSession(modelBytes, options);
        this.inputNames = session.getInputNames();

        Set<String> outputNames = session.getOutputNames();
        this.outputName = outputNames.contains(DEFAULT_OUTPUT_NAME)
                ? DEFAULT_OUTPUT_NAME
                : outputNames.iterator().next();
        log.info("ONNX embedding model ready: inputs={}, output={}, threads={}",
                inputNames, outputName, Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors())));
    }

    private static HuggingFaceTokenizer loadTokenizer(Resource resource, Path cacheDir, int maxLength)
            throws IOException {
        Map<String, String> options = new HashMap<>();
        options.put("truncation", "true");
        options.put("maxLength", String.valueOf(Math.max(16, maxLength)));
        try (InputStream in = openResource(resource, cacheDir)) {
            return HuggingFaceTokenizer.newInstance(in, options);
        }
    }

    @Override
    public float[] embed(String text) {
        if (text == null || text.isBlank()) {
            return new float[0];
        }
        Encoding encoding = tokenizer.encode(text);
        long[] ids = encoding.getIds();
        long[] mask = encoding.getAttentionMask();
        long[] typeIds = encoding.getTypeIds();
        long[] shape = {1, ids.length};

        Map<String, OnnxTensor> inputs = new HashMap<>();
        try (OnnxTensor idsTensor = OnnxTensor.createTensor(environment, LongBuffer.wrap(ids), shape);
             OnnxTensor maskTensor = OnnxTensor.createTensor(environment, LongBuffer.wrap(mask), shape)) {

            inputs.put("input_ids", idsTensor);
            inputs.put("attention_mask", maskTensor);
            OnnxTensor typeTensor = null;
            if (inputNames.contains("token_type_ids")) {
                typeTensor = OnnxTensor.createTensor(environment, LongBuffer.wrap(typeIds), shape);
                inputs.put("token_type_ids", typeTensor);
            }

            try (OrtSession.Result result = session.run(inputs, Set.of(outputName))) {
                OnnxValue value = result.get(outputName)
                        .orElseThrow(() -> new IllegalStateException("ONNX model did not return " + outputName));
                float[][][] hiddenStates = (float[][][]) value.getValue();
                return meanPoolAndNormalize(hiddenStates[0], mask);
            } finally {
                if (typeTensor != null) {
                    typeTensor.close();
                }
            }
        } catch (OrtException e) {
            throw new IllegalStateException("ONNX embedding inference failed: " + e.getMessage(), e);
        }
    }

    private static float[] meanPoolAndNormalize(float[][] tokenEmbeddings, long[] attentionMask) {
        int dimensions = tokenEmbeddings[0].length;
        float[] pooled = new float[dimensions];
        int tokens = 0;
        for (int i = 0; i < tokenEmbeddings.length && i < attentionMask.length; i++) {
            if (attentionMask[i] == 0) {
                continue;
            }
            tokens++;
            for (int d = 0; d < dimensions; d++) {
                pooled[d] += tokenEmbeddings[i][d];
            }
        }
        if (tokens == 0) {
            tokens = 1;
        }
        double norm = 0.0;
        for (int d = 0; d < dimensions; d++) {
            pooled[d] /= tokens;
            norm += (double) pooled[d] * pooled[d];
        }
        norm = Math.sqrt(norm);
        if (norm > 1e-9) {
            for (int d = 0; d < dimensions; d++) {
                pooled[d] = (float) (pooled[d] / norm);
            }
        }
        return pooled;
    }

    @Override
    public float[] embed(Document document) {
        return embed(document.getText());
    }

    @Override
    public EmbeddingResponse call(EmbeddingRequest request) {
        List<String> instructions = request.getInstructions();
        List<Embedding> embeddings = new ArrayList<>(instructions.size());
        for (int i = 0; i < instructions.size(); i++) {
            embeddings.add(new Embedding(embed(instructions.get(i)), i));
        }
        return new EmbeddingResponse(embeddings);
    }

    private static InputStream openResource(Resource resource, Path cacheDir) throws IOException {
        if (isRemote(resource)) {
            Path cached = cachedPath(resource, cacheDir);
            if (!Files.isRegularFile(cached) || Files.size(cached) == 0) {
                download(resource, cached);
            }
            return Files.newInputStream(cached);
        }
        return resource.getInputStream();
    }

    private static byte[] readResource(Resource resource, Path cacheDir) throws IOException {
        try (InputStream in = openResource(resource, cacheDir)) {
            return in.readAllBytes();
        }
    }

    private static boolean isRemote(Resource resource) {
        String description = resource.getDescription();
        return description.startsWith("URL [http://") || description.startsWith("URL [https://")
                || description.startsWith("http://") || description.startsWith("https://");
    }

    private static Path cachedPath(Resource resource, Path cacheDir) {
        Path dir = cacheDir != null ? cacheDir : Path.of(System.getProperty("java.io.tmpdir"), "onnx-cache");
        String url = resource.getDescription();
        String fileName = url.substring(url.lastIndexOf('/') + 1);
        if (fileName.isBlank() || fileName.contains("]")) {
            fileName = "model.bin";
        }
        return dir.resolve(hash(url) + "-" + fileName);
    }

    private static void download(Resource resource, Path target) throws IOException {
        Files.createDirectories(target.getParent());
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        log.info("Downloading ONNX resource {} -> {}", resource.getDescription(), target);
        try (InputStream in = resource.getInputStream()) {
            Files.copy(in, temp, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
        log.info("Cached ONNX resource ({} bytes)", Files.size(target));
    }

    private static String hash(String value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(value.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest).substring(0, 16);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }

    public int maxSequenceLength() {
        return tokenizer.getMaxLength();
    }
}
