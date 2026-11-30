package com.example.nadeuri.play.controller;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/** 나들이 달리기 게임 화면 (누구나). 점수는 브라우저에만 저장한다 (js/play.js) */
@Controller
public class PlayController {

    @GetMapping("/play")
    public String play() {
        return "play";
    }
}
