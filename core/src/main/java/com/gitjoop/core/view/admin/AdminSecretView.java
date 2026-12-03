package com.gitjoop.core.view.admin;

/**
 * 비밀값 하나가 들어 있는지 (A5). 값은 담지 않는다.
 *
 * @param name 환경 변수 이름 (예: GITHUB_TOKEN)
 */
public record AdminSecretView(String name, boolean present) {}
