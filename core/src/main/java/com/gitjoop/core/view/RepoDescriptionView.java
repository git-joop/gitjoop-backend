package com.gitjoop.core.view;

import java.util.List;

public record RepoDescriptionView(
        List<String> features,
        List<ParagraphView> what,
        List<ParagraphView> how,
        List<FlowStepView> flow,
        List<ParagraphView> who) {}
