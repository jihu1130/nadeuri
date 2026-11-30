package com.example.nadeuri.play;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 나들이 달리기: 로그인 없이 열리고 홈에서 갈 수 있다 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("h2")
class PlayTest {

    @Autowired MockMvc mvc;

    @Test
    void 누구나_게임을_열_수_있고_홈에_바로가기가_있다() throws Exception {
        mvc.perform(get("/play")).andExpect(status().isOk())
                .andExpect(content().string(containsString("id=\"playCanvas\"")))
                .andExpect(content().string(containsString("/js/play.js")));
        mvc.perform(get("/")).andExpect(content().string(containsString("href=\"/play\"")));
    }
}
