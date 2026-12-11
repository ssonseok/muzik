-- 부하 테스트 전용 가상 데이터. 빈 테스트 DB 에서만 실행한다 (운영 DB 금지).
-- 회원 10,000명(id 1~10000), 1인당 친구 10명(앞뒤 5명씩). 비밀번호는 로그인 불가능한 값.
SET SESSION cte_max_recursion_depth = 10000;

INSERT INTO users (user_id, login_id, password, nickname)
WITH RECURSIVE seq AS (SELECT 1 n UNION ALL SELECT n + 1 FROM seq WHERE n < 10000)
SELECT n, CONCAT('load', n), '!', CONCAT('load', n) FROM seq;

INSERT INTO user_status (user_id, status)
SELECT user_id, 'OFFLINE' FROM users;

INSERT INTO user_friend (current_user_id, friend_user_id, status)
SELECT u.user_id, MOD(u.user_id - 1 + d.k + 10000, 10000) + 1, 'ACCEPTED'
FROM users u
JOIN (SELECT -5 k UNION ALL SELECT -4 UNION ALL SELECT -3 UNION ALL SELECT -2 UNION ALL SELECT -1
      UNION ALL SELECT 1 UNION ALL SELECT 2 UNION ALL SELECT 3 UNION ALL SELECT 4 UNION ALL SELECT 5) d;

ANALYZE TABLE users, user_status, user_friend;
