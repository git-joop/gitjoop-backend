package com.gitjoop.core.view;

import java.util.List;

public record DetailSectionView(
        String anchorId,
        String number,
        String heading,
        List<ParagraphView> paragraphs,
        List<FlowStepView> flow,
        List<DetailBlockView> blocks) {

    public DetailSectionView {
        paragraphs = List.copyOf(paragraphs);
        flow = List.copyOf(flow);
        blocks = List.copyOf(blocks);
    }
}
