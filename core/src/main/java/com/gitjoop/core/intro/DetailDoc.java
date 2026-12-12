package com.gitjoop.core.intro;

import java.util.List;
import org.jspecify.annotations.Nullable;

public record DetailDoc(List<Section> sections) {

    public DetailDoc {
        sections = List.copyOf(sections);
    }

    public record Section(
            String title, List<String> paragraphs, @Nullable List<FlowStep> flow) {

        public Section {
            paragraphs = List.copyOf(paragraphs);
            flow = flow == null ? null : List.copyOf(flow);
        }
    }

    public record FlowStep(String name, String description) {}
}
