package com.resolveiq.ai;

import java.util.List;

public record ResolutionResult(String summary, List<String> possibleCauses, List<String> troubleshootingSteps,
                               String recommendedResolution, String reasoning, List<Integer> sourceNumbers,
                               double confidence) {
}
