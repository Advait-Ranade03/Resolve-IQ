package com.resolveiq.mapper;

import com.resolveiq.dto.AiDtos.FeedbackResponse;
import com.resolveiq.dto.AiDtos.RecommendationResponse;
import com.resolveiq.entity.AiFeedback;
import com.resolveiq.entity.AiRecommendation;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public class RecommendationMapper {

    public RecommendationResponse toResponse(AiRecommendation r, List<AiFeedback> feedback) {
        return RecommendationResponse.builder()
                .id(r.getId()).type(r.getType()).status(r.getStatus()).decision(r.getDecision())
                .category(r.getSuggestedCategory()).priority(r.getSuggestedPriority()).severity(r.getSeverity())
                .supportTeam(r.getSuggestedTeam()).summary(r.getSummary())
                .recommendedResolution(r.getRecommendedResolution()).reasoning(r.getReasoning())
                .keywords(r.getKeywords()).possibleCauses(r.getPossibleCauses())
                .troubleshootingSteps(r.getTroubleshootingSteps()).sources(r.getSources())
                .confidence(r.getConfidence()).provider(r.getProvider()).model(r.getModel()).attempts(r.getAttempts())
                .latencyMs(r.getLatencyMs()).errorMessage(r.getErrorMessage()).createdAt(r.getCreatedAt())
                .feedback(feedback.stream().map(f -> new FeedbackResponse(f.getUser().getFullName(), f.getDecision(),
                        f.getEditedContent(), f.getComment(), f.getCreatedAt())).toList())
                .build();
    }
}
