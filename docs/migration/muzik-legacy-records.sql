-- =====================================================================================
-- 노래 퀴즈 옛 기록(game_history, game_history_result) -> 새 기록 구조 이관 (1회만 실행)
--
-- 실행 시점: 새 코드 배포 후 (ddl-auto 가 새 테이블을 만든 뒤). 새 코드는 옛 테이블에 더 이상 쓰지 않으므로
--           배포 이후의 판과 겹치지 않는다. 배포 후 이미 생긴 누적 통계 행에는 "더하기"로 합친다.
--
-- 옛 기록에서 알 수 없는 것과 처리
--   - 출제 곡 수: 저장된 적 없음 -> muzik_record_detail.music_count = 0 (= 모름)
--     정답률은 "출제 곡 수를 아는 판"만으로 계산하므로, 누적 통계의 correct_count/music_count 에는 더하지 않는다.
--   - 맞힌 곡 수: 점수 / 10 (정답 1곡 = 10점) 으로 판 기록에만 남긴다.
--   - 순위: 옛 데이터는 동점도 1, 2 로 나뉘어 있어 점수로 다시 계산 (동점 = 같은 순위)
--   - 승패: 새 규칙과 같다 (1위 + 0점 초과 = WIN)
--   - 방 번호: 모름 -> room_id = NULL (이관된 판 표시로도 쓰인다)
--
-- 실행 전 확인 (둘 다 0 이어야 한다)
--   SELECT COUNT(*) FROM game_record WHERE game_type = 'muzik' AND room_id IS NULL;   -- 이미 이관했으면 > 0
--   SELECT COUNT(*) FROM (SELECT game_history_id, user_id FROM game_history_result
--                         GROUP BY game_history_id, user_id HAVING COUNT(*) > 1) d; -- 한 판에 같은 유저 중복
--
-- ALTER 는 MariaDB 에서 자동 커밋되므로 트랜잭션은 INSERT 구간에만 건다.
-- 중간에 실패하면: ROLLBACK 후 ALTER TABLE game_record DROP COLUMN legacy_history_id; 하고 원인 수정 후 재실행.
-- =====================================================================================

ALTER TABLE game_record ADD COLUMN legacy_history_id BIGINT NULL;

BEGIN;

-- 1) 판 (참가자가 한 명도 없는 옛 판은 제외)
INSERT INTO game_record (game_type, room_id, player_count, ended_at, legacy_history_id)
SELECT 'muzik', NULL,
       (SELECT COUNT(*) FROM game_history_result r WHERE r.game_history_id = h.game_history_id),
       h.played_at, h.game_history_id
FROM game_history h
WHERE EXISTS (SELECT 1 FROM game_history_result r WHERE r.game_history_id = h.game_history_id);

-- 2) 판 상세 (출제 곡 수 모름 = 0)
INSERT INTO muzik_record_detail (record_id, genre, music_count, start_year, end_year)
SELECT g.record_id, h.play_genre, 0, NULL, NULL
FROM game_record g
JOIN game_history h ON h.game_history_id = g.legacy_history_id;

-- 3) 참가자별 승패 (1위 = 나보다 점수가 높은 사람이 없음, 0점은 승리 아님)
INSERT INTO game_record_player (record_id, user_id, result)
SELECT g.record_id, r.user_id,
       CASE WHEN r.final_score > 0
                 AND NOT EXISTS (SELECT 1 FROM game_history_result o
                                 WHERE o.game_history_id = r.game_history_id AND o.final_score > r.final_score)
            THEN 'WIN' ELSE 'LOSE' END
FROM game_history_result r
JOIN game_record g ON g.legacy_history_id = r.game_history_id;

-- 4) 참가자 상세 (순위 = 나보다 점수가 높은 사람 수 + 1)
INSERT INTO muzik_player_result (record_player_id, score, correct_count, ranking)
SELECT p.record_player_id, r.final_score, FLOOR(r.final_score / 10),
       1 + (SELECT COUNT(*) FROM game_history_result o
            WHERE o.game_history_id = r.game_history_id AND o.final_score > r.final_score)
FROM game_history_result r
JOIN game_record g ON g.legacy_history_id = r.game_history_id
JOIN game_record_player p ON p.record_id = g.record_id AND p.user_id = r.user_id;

-- 5) 누적 통계에 더하기 (배포 후 생긴 행이 있으면 합산)
INSERT INTO user_game_stats (user_id, game_type, plays, wins, leaves)
SELECT p.user_id, 'muzik', COUNT(*), SUM(CASE WHEN p.result = 'WIN' THEN 1 ELSE 0 END), 0
FROM game_record_player p
JOIN game_record g ON g.record_id = p.record_id
WHERE g.legacy_history_id IS NOT NULL
GROUP BY p.user_id
ON DUPLICATE KEY UPDATE plays = plays + VALUES(plays), wins = wins + VALUES(wins);

INSERT INTO muzik_user_stats (user_id, total_score, best_score, correct_count, music_count)
SELECT p.user_id, SUM(m.score), MAX(m.score), 0, 0
FROM game_record_player p
JOIN game_record g ON g.record_id = p.record_id
JOIN muzik_player_result m ON m.record_player_id = p.record_player_id
WHERE g.legacy_history_id IS NOT NULL
GROUP BY p.user_id
ON DUPLICATE KEY UPDATE total_score = total_score + VALUES(total_score),
                        best_score = GREATEST(best_score, VALUES(best_score));

INSERT INTO muzik_genre_stats (user_id, genre, plays, correct_count, music_count)
SELECT p.user_id, d.genre, COUNT(*), 0, 0
FROM game_record_player p
JOIN game_record g ON g.record_id = p.record_id
JOIN muzik_record_detail d ON d.record_id = g.record_id
WHERE g.legacy_history_id IS NOT NULL
GROUP BY p.user_id, d.genre
ON DUPLICATE KEY UPDATE plays = plays + VALUES(plays);

COMMIT;

ALTER TABLE game_record DROP COLUMN legacy_history_id;

-- 실행 후 확인: 옛 결과 행 수 == 이관된 참가자 행 수
--   SELECT (SELECT COUNT(*) FROM game_history_result) AS legacy_rows,
--          (SELECT COUNT(*) FROM game_record_player p JOIN game_record g ON g.record_id = p.record_id
--           WHERE g.game_type = 'muzik' AND g.room_id IS NULL) AS migrated_rows;
-- 옛 테이블(game_history, game_history_result)은 확인이 끝날 때까지 지우지 않는다.
