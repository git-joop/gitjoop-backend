package com.gitjoop.core.view.admin;

import com.gitjoop.core.config.RunEnvironment;

/**
 * 모든 관리 화면 공통 머리의 실행 환경 표시 (F-034, 04-ui-design.md §11.1). 모델 속성 {@code admin}.
 *
 * @param environmentLabel {@link RunEnvironment#label()}: "운영" / "개발" / "로컬"
 * @param production       운영이면 true (띠 색·높이)
 */
public record AdminHeaderView(RunEnvironment environment, String environmentLabel, boolean production) {}
