package com.resolveiq.embedding;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.stereotype.Component;

/**
 * Feature hashing: words and word pairs are hashed into a fixed number of buckets. No model, no
 * network, same result every time. It finds shared vocabulary, not shared meaning - "VPN drops" matches
 * "VPN keeps dropping" but not "remote access is unstable".
 */
@Component
public class HashingEmbeddingProvider implements EmbeddingProvider {

    private static final Set<String> STOP_WORDS = Set.of("a", "an", "and", "any", "are", "as", "at", "be", "been", "but",
            "by", "can", "do", "does", "for", "from", "had", "has", "have", "how", "i", "if", "in", "is", "it", "its",
            "me", "my", "no", "not", "of", "on", "or", "our", "please", "should", "so", "that", "the", "then", "there",
            "they", "this", "to", "up", "us", "was", "we", "what", "when", "where", "which", "who", "will", "with",
            "would", "you", "your");

    @Override
    public String model() {
        return "feature-hashing-v1";
    }

    @Override
    public List<float[]> embed(List<String> texts, Purpose purpose) {
        return texts.stream().map(HashingEmbeddingProvider::embed).toList();
    }

    private static float[] embed(String text) {
        List<String> tokens = tokenize(text);
        Map<String, Double> weights = new HashMap<>();
        for (int i = 0; i < tokens.size(); i++) {
            weights.merge(tokens.get(i), 1.0, Double::sum);
            if (i > 0) {
                weights.merge(tokens.get(i - 1) + ' ' + tokens.get(i), 0.5, Double::sum);
            }
        }
        float[] vector = new float[DIMENSIONS];
        weights.forEach((feature, weight) -> {
            int hash = mix(feature.hashCode());
            // A sign taken from an independent bit lets collisions cancel out instead of piling up.
            float sign = (hash >>> 31) == 0 ? 1f : -1f;
            vector[(hash & 0x7fffffff) % DIMENSIONS] += (float) (sign * Math.sqrt(weight));
        });
        return normalize(vector);
    }

    private static List<String> tokenize(String text) {
        List<String> tokens = new ArrayList<>();
        for (String word : text.toLowerCase().replaceAll("(?<=\\w)-(?=\\w)", "").split("[^\\p{L}\\p{N}]+")) {
            if (word.length() > 1 && !STOP_WORDS.contains(word)) {
                tokens.add(stem(word));
            }
        }
        return tokens;
    }

    /** Crude suffix stripping so that drop, drops, dropped and dropping share a bucket. */
    private static String stem(String word) {
        for (String suffix : List.of("ing", "ed", "es", "s")) {
            if (word.length() - suffix.length() >= 3 && word.endsWith(suffix) && !word.endsWith("ss")) {
                String stem = word.substring(0, word.length() - suffix.length());
                int n = stem.length();
                return n > 3 && stem.charAt(n - 1) == stem.charAt(n - 2) ? stem.substring(0, n - 1) : stem;
            }
        }
        return word;
    }

    private static int mix(int h) {
        h ^= h >>> 16;
        h *= 0x85ebca6b;
        h ^= h >>> 13;
        h *= 0xc2b2ae35;
        return h ^ (h >>> 16);
    }

    private static float[] normalize(float[] vector) {
        double sum = 0;
        for (float v : vector) {
            sum += v * v;
        }
        if (sum == 0) {
            // Cosine distance is undefined for a zero vector; use an arbitrary fixed direction.
            vector[0] = 1f;
            return vector;
        }
        float norm = (float) Math.sqrt(sum);
        for (int i = 0; i < vector.length; i++) {
            vector[i] /= norm;
        }
        return vector;
    }
}
