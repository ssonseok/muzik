// 라이어 방 - 내 차례 알림음 (소리 파일 없이 브라우저가 직접 만든다. 막혀 있으면 조용히 건너뜀)

let audioContext = null;

function playTurnSound() {
    try {
        const AudioCtx = window.AudioContext || window.webkitAudioContext;
        if (!AudioCtx) {
            return;
        }
        audioContext = audioContext || new AudioCtx();
        if (audioContext.state === 'suspended') {
            audioContext.resume();
        }
        [660, 880].forEach((frequency, index) => {
            const oscillator = audioContext.createOscillator();
            const gain = audioContext.createGain();
            const start = audioContext.currentTime + index * 0.16;
            oscillator.type = 'triangle';
            oscillator.frequency.value = frequency;
            gain.gain.setValueAtTime(0.0001, start);
            gain.gain.exponentialRampToValueAtTime(0.25, start + 0.02);
            gain.gain.exponentialRampToValueAtTime(0.0001, start + 0.15);
            oscillator.connect(gain);
            gain.connect(audioContext.destination);
            oscillator.start(start);
            oscillator.stop(start + 0.16);
        });
    } catch (e) {
        // 자동 재생이 막힌 브라우저: 소리만 생략
    }
}
