package com.gitjoop.core.intro;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record DetailDoc(int version, List<Section> sections) {

    public static final int PARAGRAPHS_AND_FLOW = 1;
    public static final int BLOCKS = 2;

    public DetailDoc {
        sections = List.copyOf(sections);
    }

    public record Section(String title, List<Block> blocks) {

        public Section {
            blocks = List.copyOf(blocks);
        }

        public static Section of(String title, List<String> paragraphs, @Nullable List<FlowStep> flow) {
            List<Block> blocks = new ArrayList<>();
            paragraphs.forEach(p -> blocks.add(new Paragraph(p)));
            if (flow != null && !flow.isEmpty()) {
                blocks.add(new Flow(flow));
            }
            return new Section(title, blocks);
        }
    }

    public sealed interface Block {}

    public record Paragraph(String text) implements Block {}

    public record Items(List<String> items) implements Block {

        public Items {
            items = List.copyOf(items);
        }
    }

    public record Flow(List<FlowStep> steps) implements Block {

        public Flow {
            steps = List.copyOf(steps);
        }
    }

    public record Columns(
            boolean linked,
            @Nullable String caption,
            List<Column> columns,
            @Nullable String result) implements Block {

        public Columns {
            columns = List.copyOf(columns);
        }
    }

    public record Code(String text) implements Block {}

    public record Release(
            @Nullable String version, @Nullable LocalDate date, List<String> items) implements Block {

        public Release {
            items = List.copyOf(items);
        }
    }

    public record FlowStep(String name, String description) {}

    public record Column(String name, List<String> lines) {

        public Column {
            lines = List.copyOf(lines);
        }
    }
}
