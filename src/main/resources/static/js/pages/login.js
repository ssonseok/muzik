const BASE_URL = `${API_BASE}/users`;

function initLoginPage() {
    const loginForm = document.getElementById('loginForm');
    if (!loginForm) return;

    loginForm.addEventListener('submit', async (e) => {
        e.preventDefault();

        const loginData = {
            loginId: document.getElementById('username').value,
            password: document.getElementById('password').value
        };

        try {
            const response = await fetch(`${BASE_URL}/login`, {
                method: 'POST',
                headers: { 'Content-Type': 'application/json' },
                body: JSON.stringify(loginData)
            });

            if (response.ok) {
                const result = await response.json();

                localStorage.setItem('accessToken', result.token);
                localStorage.setItem('userId', result.userId);
                localStorage.setItem('nickname', result.nickname);

                // 첫 화면(index)은 페이지 이동 없이 로그인하므로 여기서 접속 연결 시작
                startPresenceConnection();

                alert(`로그인 성공! ${result.nickname}님 환영합니다.`);

                navigateTo('gameMenu');
            } else {
                const errorText = await readErrorMessage(response);
                alert(errorText || "아이디 또는 비밀번호가 올바르지 않습니다.");
            }
        } catch (error) {
            console.error('Error:', error);
            alert('서버 연결 실패');
        }
    });
}