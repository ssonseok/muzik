package son.suck.muzik.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import son.suck.muzik.domain.LiarWord;
import son.suck.muzik.repository.LiarWordRepository;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * 라이어 제시어 기본 데이터. 테이블이 비어 있을 때만 resources/liar/words.csv ("카테고리,단어") 를 넣는다.
 * 운영 DB 에 직접 SQL 을 돌리지 않아도 새 서버(AWS 등)에서 바로 게임을 할 수 있게 하기 위함.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class LiarWordSeeder implements ApplicationRunner {

    static final String WORDS_FILE = "liar/words.csv";

    private final LiarWordRepository wordRepository;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (wordRepository.count() > 0) {
            return;
        }
        List<LiarWord> words = readWords();
        wordRepository.saveAll(words);
        log.info("라이어 제시어 기본 데이터 {}개 입력", words.size());
    }

    static List<LiarWord> readWords() {
        List<LiarWord> words = new ArrayList<>();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(
                new ClassPathResource(WORDS_FILE).getInputStream(), StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                line = line.strip();
                if (line.isEmpty() || line.startsWith("#")) {
                    continue;
                }
                String[] parts = line.split(",", 2);
                words.add(new LiarWord(parts[0].strip(), parts[1].strip()));
            }
        } catch (IOException e) {
            throw new UncheckedIOException("라이어 제시어 파일을 읽을 수 없습니다: " + WORDS_FILE, e);
        }
        return words;
    }
}
