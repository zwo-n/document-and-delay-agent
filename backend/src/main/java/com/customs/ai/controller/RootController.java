package com.customs.ai.controller;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class RootController {

    @GetMapping("/")
    public Map<String, String> root() {
        return Map.of(
                "service", "AI 기반 통관 서류 자동 작성 및 검토 서비스",
                "version", "0.1.0",
                "disclaimer", "본 서비스는 실제 법률/통관 판단을 대체하지 않는 검토 보조 도구입니다."
        );
    }
}
