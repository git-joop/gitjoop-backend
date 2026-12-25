package com.gitjoop.core.digest;

import com.gitjoop.core.format.DisplayText;
import com.gitjoop.core.format.InlineMarks;
import com.gitjoop.core.intro.DetailDoc;
import com.gitjoop.core.intro.DetailDocJson;
import com.gitjoop.core.view.DetailBlockView;
import com.gitjoop.core.view.DetailColumnView;
import com.gitjoop.core.view.DetailColumnsView;
import com.gitjoop.core.view.DetailSectionView;
import com.gitjoop.core.view.DetailView;
import com.gitjoop.core.view.FlowStepView;
import com.gitjoop.core.view.ParagraphView;
import com.gitjoop.core.view.RepoCardView;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public final class DetailViews {

    private DetailViews() {}

    public static @Nullable DetailView read(@Nullable String detailDocJson, String cardAnchorId, LocalDate introDate) {
        return DetailDocJson.read(detailDocJson)
                .map(doc -> of(doc, cardAnchorId, introDate))
                .orElse(null);
    }

    public static @Nullable DetailView of(DetailDoc doc, String cardAnchorId, LocalDate introDate) {
        if (doc.sections().isEmpty()) {
            return null;
        }
        List<DetailSectionView> sections = new ArrayList<>();
        int number = 1;
        for (DetailDoc.Section s : doc.sections()) {
            List<DetailBlockView> blocks =
                    s.blocks().stream().map(b -> block(b, introDate)).toList();
            sections.add(new DetailSectionView(
                    cardAnchorId + ":" + number,
                    String.valueOf(number),
                    s.title(),
                    blocks.stream()
                            .map(DetailBlockView::text)
                            .filter(Objects::nonNull)
                            .toList(),
                    blocks.stream()
                            .filter(DetailBlockView::hasSteps)
                            .findFirst()
                            .map(DetailBlockView::steps)
                            .orElse(List.of()),
                    blocks));
            number++;
        }
        return new DetailView(doc.version(), sections);
    }

    public static List<String> easyParagraphs(RepoCardView card) {
        List<String> all = card.easyParagraphs();
        DetailView detail = card.detailView();
        return detail != null && detail.firstParagraphOnly()
                ? all.stream().limit(1).toList()
                : all;
    }

    public static List<FlowStepView> flow(@Nullable List<DetailDoc.FlowStep> steps) {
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

    private static DetailBlockView block(DetailDoc.Block block, LocalDate introDate) {
        return switch (block) {
            case DetailDoc.Paragraph p ->
                new DetailBlockView(paragraph(p.text()), null, List.of(), List.of(), null, null);
            case DetailDoc.Items i -> new DetailBlockView(null, null, paragraphs(i.items()), List.of(), null, null);
            case DetailDoc.Flow f -> new DetailBlockView(null, null, List.of(), flow(f.steps()), null, null);
            case DetailDoc.Columns c -> new DetailBlockView(null, null, List.of(), List.of(), columns(c), null);
            case DetailDoc.Code c -> new DetailBlockView(null, null, List.of(), List.of(), null, c.text());
            case DetailDoc.Release r ->
                new DetailBlockView(
                        null,
                        DisplayText.versionLabel(r.version(), r.date(), introDate),
                        paragraphs(r.items()),
                        List.of(),
                        null,
                        null);
        };
    }

    private static DetailColumnsView columns(DetailDoc.Columns c) {
        return new DetailColumnsView(
                c.linked(),
                c.caption() == null ? null : paragraph(c.caption()),
                c.columns().stream()
                        .map(column -> new DetailColumnView(column.name(), paragraphs(column.lines())))
                        .toList(),
                c.result() == null ? null : paragraph(c.result()));
    }

    private static List<ParagraphView> paragraphs(List<String> texts) {
        return texts.stream().map(DetailViews::paragraph).toList();
    }

    private static ParagraphView paragraph(String text) {
        return new ParagraphView(InlineMarks.parse(text));
    }
}
