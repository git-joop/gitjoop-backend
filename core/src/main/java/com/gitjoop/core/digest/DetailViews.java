package com.gitjoop.core.digest;

import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.ParagraphView;
import java.util.ArrayList;
import java.util.List;
import org.jspecify.annotations.Nullable;

public final class DetailViews {

    private DetailViews() {}

    public static @Nullable DetailView read(@Nullable String detailDocJson, String cardAnchorId) {
        if (detailDocJson == null) {
            return null;
        }
        return DetailDocJson.read(detailDocJson)
                .map(doc -> of(doc, cardAnchorId))
                .orElse(null);
    }

    public static @Nullable DetailView of(DetailDoc doc, String cardAnchorId) {
        if (doc.sections().isEmpty()) {
            return null;
        }
        List<DetailSectionView> sections = new ArrayList<>();
        int number = 1;
        for (DetailDoc.Section s : doc.sections()) {
            sections.add(new DetailSectionView(
                    cardAnchorId + ":" + number,
                    String.valueOf(number),
                    s.title(),
                    s.paragraphs().stream()
                            .map(p -> new ParagraphView(InlineMarks.parse(p)))
                            .toList(),
                    flow(s.flow())));
            number++;
        }
        return new DetailView(sections);
    }

    private static List<FlowStepView> flow(@Nullable List<DetailDoc.FlowStep> steps) {
        if (steps == null) {
            return List.of();
        }
        List<FlowStepView> flow = new ArrayList<>();
        for (int i = 0; i < steps.size(); i++) {
            DetailDoc.FlowStep step = steps.get(i);
            flow.add(new FlowStepView(String.valueOf(i + 1), step.name(), InlineMarks.parse(step.description())));
        }
        return flow;
    }
}
