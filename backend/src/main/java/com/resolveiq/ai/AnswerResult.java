package com.resolveiq.ai;

import java.util.List;

public record AnswerResult(boolean answered, String answer, List<Integer> sourceNumbers) {
}
