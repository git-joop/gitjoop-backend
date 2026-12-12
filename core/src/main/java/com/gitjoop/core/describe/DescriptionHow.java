package com.gitjoop.core.describe;

import com.gitjoop.core.intro.DetailDoc;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record DescriptionHow(
        List<String> paragraphs, @Nullable List<DetailDoc.FlowStep> flow) {

    public DescriptionHow {
        paragraphs = List.copyOf(paragraphs);
        flow = flow == null ? null : List.copyOf(flow);
    }
}
