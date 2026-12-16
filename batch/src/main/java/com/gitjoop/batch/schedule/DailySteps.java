package com.gitjoop.batch.schedule;

import com.gitjoop.batch.analyze.AnalyzeStep;
import com.gitjoop.batch.collect.CollectStep;
import com.gitjoop.batch.detail.DetailStep;
import com.gitjoop.batch.select.SelectStep;
import com.gitjoop.batch.send.PrepareStep;
import com.gitjoop.batch.send.SendStep;
import org.springframework.stereotype.Component;

@Component
public record DailySteps(
        CollectStep collect,
        SelectStep select,
        DetailStep detail,
        AnalyzeStep analyze,
        PrepareStep prepare,
        SendStep send) {}
