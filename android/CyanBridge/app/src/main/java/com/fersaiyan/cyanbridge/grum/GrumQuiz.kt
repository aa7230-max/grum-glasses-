package com.fersaiyan.cyanbridge.grum

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.fersaiyan.cyanbridge.ai.questions.AssistantSpeaker
import com.fersaiyan.cyanbridge.shared.eye.GrumEyeScript
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

/**
 * 음성 암기 퀴즈 — 이동 중에 귀로 외우기: 구름 안경이 단답카드 문제집(전기·위험물 실기)을 한 장씩 읽어 주고,
 * 잠깐 생각할 시간을 준 뒤 정답과 암기 메모를 읽어 줍니다. 화면에서 정답 보기 / 다음 / 멈추기를 누를 수 있어요.
 * 전부 폰 안에서 도는 TTS라 데이터·요금이 들지 않아요. 단답카드 문제집은 구름 서버 answerbook 과 같은 카드예요.
 */
object GrumQuiz {
    private const val TAG = "GrumQuiz"
    private const val THINK_MS = 6_500L
    private const val TAIL_MS = 1_800L

    data class Card(val subject: String, val question: String, val answer: String, val memo: String = "")

    data class QuizState(
        val active: Boolean = false,
        val index: Int = 0,
        val total: Int = 0,
        val subject: String = "",
        val question: String = "",
        val answer: String = "",
        val memo: String = "",
        val revealed: Boolean = false,
        val stage: String = "",
        val done: Int = 0,
    )

    private val _state = MutableStateFlow(QuizState())
    val state: StateFlow<QuizState> = _state.asStateFlow()

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var job: Job? = null
    private var listenJob: Job? = null
    private var order: List<Card> = emptyList()
    private var speaker: AssistantSpeaker? = null
    private var recognizer: SpeechRecognizer? = null

    @Volatile private var skip = false
    @Volatile private var stopped = false

    /** Starts a round of [count] cards in random order; [subject] narrows to one part when given. */
    fun start(context: Context, count: Int = 10, subject: String? = null) {
        val app = context.applicationContext
        if (job?.isActive == true) return
        val pool = if (subject.isNullOrBlank()) CARDS else CARDS.filter { it.subject == subject }
        order = pool.shuffled().take(count)
        if (order.isEmpty()) return
        skip = false
        stopped = false
        _state.value = QuizState(active = true, total = order.size, stage = "퀴즈를 준비하는 중…")
        job = scope.launch {
            try {
                runQuiz(app)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "quiz failed: ${e.javaClass.simpleName}")
                _state.value = _state.value.copy(active = false, stage = "퀴즈를 멈췄어요.")
            } finally {
                stopListening()
            }
        }
        // 말로 "멈춰 / 그만 / 정지 / 끝 / 스톱" 하면 문제를 읽는 중이든 생각할 시간이든 바로 멈춰요.
        listenJob = scope.launch { listenForStop(app) }
    }

    /** 정답 보기 / 듣기: skips the thinking pause and reads the answer now. */
    fun reveal(context: Context) {
        if (_state.value.active && !_state.value.revealed) skip = true
    }

    /** 다음 문제. */
    fun next(context: Context) {
        if (_state.value.active) skip = true
    }

    /** 멈추기: stops the quiz and its speech at once, even in the middle of a sentence. */
    fun stop(context: Context) {
        skip = true
        stopped = true
        runCatching { speaker?.stopSpeaking() }
        job?.cancel()
        job = null
        stopListening()
        _state.value = _state.value.copy(active = false, revealed = false, stage = "퀴즈를 멈췄어요.")
    }

    private fun stopListening() {
        listenJob?.cancel()
        listenJob = null
        runCatching { recognizer?.cancel() }
    }

    private suspend fun runQuiz(app: Context) {
        val sp = speaker ?: AssistantSpeaker(app).also { speaker = it }
        runCatching { sp.awaitStarted() }
        var done = 0
        for ((i, card) in order.withIndex()) {
            if (!scope.isActive || !_state.value.active) break
            skip = false
            _state.value = _state.value.copy(
                index = i,
                total = order.size,
                subject = card.subject,
                question = card.question,
                answer = card.answer,
                memo = card.memo,
                revealed = false,
                stage = "문제를 읽어 줘요",
                done = done,
            )
            say(sp, "문제. ${card.question}")
            if (!scope.isActive || !_state.value.active) break
            _state.value = _state.value.copy(stage = "생각할 시간… (정답 보기를 누르면 바로)")
            var waited = 0L
            while (waited < THINK_MS && !skip && scope.isActive && _state.value.active) {
                delay(100)
                waited += 100
            }
            if (!scope.isActive || !_state.value.active) break
            _state.value = _state.value.copy(revealed = true, stage = "정답")
            val spoken = buildString {
                append("정답. ${card.answer}")
                if (card.memo.isNotBlank()) append(" 암기. ${card.memo}")
            }
            say(sp, spoken)
            done += 1
            _state.value = _state.value.copy(done = done)
            skip = false
            var tail = 0L
            while (tail < TAIL_MS && !skip && scope.isActive && _state.value.active) {
                delay(100)
                tail += 100
            }
        }
        if (_state.value.active) {
            _state.value = _state.value.copy(active = false, stage = "퀴즈 끝 · $done 문제 봤어요")
            _state.value = _state.value.copy(revealed = false)
        }
        stopListening()
    }

    /** One short microphone window while the quiz runs: true when the owner said a stop word. */
    private suspend fun listenForStop(app: Context) {
        if (app.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        if (!SpeechRecognizer.isRecognitionAvailable(app)) return
        while (scope.isActive && !stopped && _state.value.active) {
            val asked = listenOnce(app)
            if (asked) {
                stop(app)
                return
            }
            delay(120)
        }
    }

    private suspend fun listenOnce(app: Context): Boolean = suspendCancellableCoroutine { cont ->
        var rec = recognizer
        if (rec == null) {
            rec = runCatching { SpeechRecognizer.createSpeechRecognizer(app) }.getOrNull()
            recognizer = rec
        }
        if (rec == null) {
            if (cont.isActive) cont.resume(false)
            return@suspendCancellableCoroutine
        }
        var done = false
        var timeoutJob: Job? = null
        fun finish(value: Boolean) {
            if (done) return
            done = true
            timeoutJob?.cancel()
            if (cont.isActive) cont.resume(value)
        }
        fun check(texts: List<String>?) {
            val first = texts?.firstOrNull()?.trim().orEmpty()
            if (first.isEmpty()) return
            // Only a short spoken command stops the quiz (a card being read aloud must not stop it).
            if (GrumEyeScript.isStopCommand(first) && GrumEyeScript.normalize(first).length <= 14) {
                runCatching { rec?.cancel() }
                finish(true)
            }
        }
        timeoutJob = scope.launch {
            delay(2_600L)
            if (!done) {
                runCatching { rec?.cancel() }
                finish(false)
            }
        }
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ko-KR")
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 900L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 700L)
        }
        runCatching {
            rec.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {}
                override fun onBeginningOfSpeech() {}
                override fun onRmsChanged(rmsdB: Float) {}
                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}
                override fun onEvent(eventType: Int, params: Bundle?) {}

                override fun onPartialResults(partialResults: Bundle?) {
                    check(partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION))
                }

                override fun onResults(results: Bundle?) {
                    val texts = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    val first = texts?.firstOrNull().orEmpty()
                    if (GrumEyeScript.isStopCommand(first) && GrumEyeScript.normalize(first).length <= 14) {
                        finish(true)
                    } else {
                        finish(false)
                    }
                }

                override fun onError(error: Int) {
                    if (error == SpeechRecognizer.ERROR_RECOGNIZER_BUSY) {
                        runCatching { rec?.cancel() }
                    }
                    finish(false)
                }
            })
            rec.startListening(intent)
        }.onFailure {
            Log.w(TAG, "quiz stop listener failed: ${it.javaClass.simpleName}")
            finish(false)
        }
        cont.invokeOnCancellation {
            timeoutJob?.cancel()
            runCatching { rec?.cancel() }
        }
    }

    /** Speaks one line and waits for it (or until stopped) so the next line never overlaps. */
    private suspend fun say(sp: AssistantSpeaker, text: String) {
        suspendCancellableCoroutine<Unit> { cont ->
            var done = false
            sp.speakVision(text) {
                if (!done) { done = true; if (cont.isActive) cont.resume(Unit) }
            }
            scope.launch {
                delay(20_000L)
                if (!done) { done = true; if (cont.isActive) cont.resume(Unit) }
            }
        }
    }

    /** The short-answer card deck (전기·위험물 실기), the same cards as 구름 서버 answerbook-cards.json. */
    val CARDS: List<Card> = listOf(
        Card("전기 실기 · 수변전 설비", "차단기 약호 VCB, ACB, GCB, OCB의 명칭", "VCB : 진공 차단기 / ACB : 기중 차단기 / GCB : 가스 차단기 / OCB : 유입 차단기", "V진공 · A공기(기중) · G가스 · O오일(유입)"),
        Card("전기 실기 · 수변전 설비", "단로기(DS)의 역할과 한계", "무부하 상태에서 회로를 개폐 / 점검·수리 시 회로를 확실하게 분리 / 부하전류·고장전류는 차단하지 못함", ""),
        Card("전기 실기 · 수변전 설비", "피뢰기가 갖추어야 할 조건", "제한전압이 낮을 것 / 속류 차단 능력이 클 것 / 방전내량이 클 것 / 상용주파 방전개시전압이 높을 것 / 충격 방전개시전압이 낮을 것", "제한전압·충격방전개시전압은 낮게, 나머지(속류차단·방전내량·상용주파방전개시)는 크게"),
        Card("전기 실기 · 수변전 설비", "CT 2차측을 개방하면 안 되는 이유", "2차측에 고전압이 유기되어 절연이 파괴될 수 있음 / 점검할 때는 2차측을 단락시킨다", ""),
        Card("전기 실기 · 수변전 설비", "PT 2차측을 단락하면 안 되는 이유", "과전류가 흘러 PT가 소손되기 때문", ""),
        Card("전기 실기 · 수변전 설비", "ZCT(영상변류기)의 용도", "지락 사고 시 영상전류(지락전류)를 검출 / 지락계전기를 동작시키는 신호로 사용", ""),
        Card("전기 실기 · 변압기·역률", "변압기 병렬운전 조건", "극성이 같을 것 / 정격전압(권수비)이 같을 것 / %임피던스 강하가 같을 것 / 내부저항과 누설리액턴스의 비가 같을 것 / 3상 : 상회전 방향과 위상변위가 같을 것", "극 · 권 · 임 · 저리 · 상 (극성·권수비·%임피던스·저항/리액턴스 비·상회전)"),
        Card("전기 실기 · 변압기·역률", "V결선의 출력비와 이용률", "출력비 : 57.7 % (√3/3) / 이용률 : 86.6 % (√3/2)", ""),
        Card("전기 실기 · 변압기·역률", "역률 개선의 효과", "전력손실 감소 / 전압강하 경감 / 설비용량의 여유 증가 / 전기요금 절감", "손실↓ 전압강하↓ 여유↑ 요금↓"),
        Card("전기 실기 · 변압기·역률", "진상용 콘덴서 용량 Qc 공식", "Qc = P(tanθ₁ − tanθ₂) [kVA] / θ₁ : 개선 전 역률각, θ₂ : 개선 후 역률각", ""),
        Card("전기 실기 · 변압기·역률", "직렬리액터의 설치 목적과 용량", "목적 : 제5고조파 제거(전압 파형 개선) / 이론상 콘덴서 용량의 4 % / 실제로는 여유를 두어 6 %", ""),
        Card("전기 실기 · 변압기·역률", "방전코일의 역할", "콘덴서를 개방할 때 잔류전하를 방전 / 감전 사고 방지", ""),
        Card("전기 실기 · 변압기·역률", "수용률·부등률·부하율 공식", "수용률 = 최대수요전력 / 부하설비용량 × 100 % / 부등률 = 각 부하 최대수요전력의 합 / 합성 최대수요전력 / 부하율 = 평균전력 / 최대전력 × 100 %", ""),
        Card("전기 실기 · 변압기·역률", "변압기의 최대 효율 조건", "철손(무부하손) = 동손(부하손)", ""),
        Card("전기 실기 · 변압기·역률", "캐스케이딩 현상", "저압 뱅킹 방식에서 저압선이 고장 나면 건전한 변압기까지 차례로 차단되는 현상", ""),
        Card("전기 실기 · 전동기·시퀀스", "농형 유도전동기 기동법 4가지", "전전압(직입) 기동 / Y-Δ 기동 / 기동보상기법 / 리액터 기동", "전 · 와이델 · 보상 · 리액터"),
        Card("전기 실기 · 전동기·시퀀스", "Y-Δ 기동 시 기동전류와 기동토크", "전전압 기동의 1/3 배", ""),
        Card("전기 실기 · 전동기·시퀀스", "동기속도 Ns 공식", "Ns = 120f / P [rpm] / f : 주파수, P : 극수", ""),
        Card("전기 실기 · 전동기·시퀀스", "유도전동기 슬립 s 공식", "s = (Ns − N) / Ns / Ns : 동기속도, N : 회전속도", ""),
        Card("전기 실기 · 전동기·시퀀스", "유도전동기 속도 제어법", "주파수 제어법 / 극수 변환법 / 전압 제어법 / 2차 저항 제어법(권선형) / 2차 여자법(권선형)", ""),
        Card("전기 실기 · 전동기·시퀀스", "3상 유도전동기 회전방향을 바꾸는 방법", "3선 중 임의의 2선의 접속을 바꾼다", ""),
        Card("전기 실기 · 전동기·시퀀스", "인터록(interlock) 회로의 목적", "한쪽 기기가 동작 중일 때 다른 쪽 기기의 동작을 막는다 / 두 기기의 동시 투입 방지", ""),
        Card("전기 실기 · 전동기·시퀀스", "열동계전기(THR)의 역할", "전동기의 과부하 보호", ""),
        Card("전기 실기 · 송배전·접지·계측", "코로나 현상 방지 대책", "복도체(다도체) 사용 / 굵은 전선 사용 / 가선금구 개량", ""),
        Card("전기 실기 · 송배전·접지·계측", "소호리액터 접지의 원리와 효과", "선로의 대지 정전용량과 병렬공진 / 1선 지락 시 지락전류를 소멸시켜 아크 소멸", ""),
        Card("전기 실기 · 송배전·접지·계측", "전선의 이도(처짐) D 공식", "D = WS² / 8T [m] / W : 전선 단위 중량, S : 경간, T : 수평 장력", ""),
        Card("전기 실기 · 송배전·접지·계측", "전압강하 공식 (단상 2선식 / 3상 3선식)", "단상 2선식 : e = 2I(R cosθ + X sinθ) / 3상 3선식 : e = √3 I(R cosθ + X sinθ)", ""),
        Card("전기 실기 · 송배전·접지·계측", "조명의 단위 (광속·광도·조도·휘도)", "광속 : lm / 광도 : cd / 조도 : lx / 휘도 : cd/m² (nt)", ""),
        Card("전기 실기 · 송배전·접지·계측", "KEC 저압 계통접지 방식 3가지", "TN 계통 / TT 계통 / IT 계통", ""),
        Card("전기 실기 · 송배전·접지·계측", "절연저항·접지저항 측정 계기", "절연저항 : 절연저항계(메거) / 접지저항 : 접지저항계(콜라우시 브리지)", ""),
        Card("위험물 실기", "정전기 발생을 방지하는 방법 3가지", "접지할 것 / 공기를 이온화할 것 / 상대습도를 70 % 이상으로 유지할 것", ""),
        Card("위험물 실기", "옥내탱크저장소에서 ① 탱크와 탱크전용실 벽 사이 ② 탱크 상호 간의 간격", "① 0.5 m 이상 / ② 0.5 m 이상", ""),
        Card("위험물 실기", "아이오딘값(요오드값)의 정의", "유지 100 g에 부가(흡수)되는 아이오딘의 g수", ""),
        Card("위험물 실기", "건성유·반건성유·불건성유의 아이오딘값 범위", "건성유 : 130 이상 / 반건성유 : 100 ~ 130 / 불건성유 : 100 이하", ""),
        Card("위험물 실기", "다음 중 건성유를 모두 고르시오. (아마인유, 들기름, 동유, 해바라기유, 면실유, 참기름, 피마자유)", "아마인유 / 들기름 / 동유 / 해바라기유", ""),
        Card("위험물 실기", "벤젠의 수소 1개가 아미노기(-NH₂)로 치환된 물질의 명칭과 화학식", "아닐린 / C₆H₅NH₂", ""),
        Card("위험물 실기", "과산화수소의 분해반응식", "2H₂O₂ → 2H₂O + O₂", ""),
        Card("위험물 실기", "염소산칼륨(KClO₃)의 열분해 반응식", "2KClO₃ → 2KCl + 3O₂", ""),
        Card("위험물 실기", "KClO₃ 1,000 g이 완전 분해될 때 발생하는 산소의 질량 [g] (K 39, Cl 35.5, O 16)", "약 391.84 g", ""),
        Card("위험물 실기", "나이트로글리세린의 화학식", "C₃H₅(ONO₂)₃", ""),
        Card("위험물 실기", "과산화수소의 저장·취급 방법 3가지", "인산·요산 등 분해방지 안정제를 넣는다 / 직사광선을 피해 서늘한 곳에 저장한다 / 밀전하지 않고 구멍 뚫린 마개를 쓴다", ""),
        Card("위험물 실기", "소요단위 1단위의 기준 (제조소·취급소 / 저장소 / 위험물)", "제조소·취급소 : 외벽 내화구조 100 m², 아니면 50 m² / 저장소 : 외벽 내화구조 150 m², 아니면 75 m² / 위험물 : 지정수량의 10배", ""),
        Card("위험물 실기", "위험물 운반용기 외부에 표시해야 할 사항", "품명·위험등급·화학명 및 수용성 / 위험물의 수량 / 수납 위험물에 따른 주의사항", ""),
        Card("위험물 실기", "위험물 취급소의 종류 4가지", "주유취급소 / 판매취급소 / 이송취급소 / 일반취급소", "일이주판 (일반 · 이송 · 주유 · 판매)"),
        Card("위험물 실기", "하론 번호를 쓰시오. ① CF₃Br ② CF₂ClBr ③ C₂F₄Br₂", "① 1301 / ② 1211 / ③ 2402", ""),
        Card("위험물 실기", "CH₂ClBr의 하론 번호", "1011", ""),
        Card("위험물 실기", "트라이나이트로톨루엔(TNT)과 트라이나이트로페놀(피크르산)의 화학식", "TNT : C₆H₂CH₃(NO₂)₃ / 피크르산 : C₆H₂OH(NO₂)₃", "TNT = 벤4메니3, 피크르산 = 벤4수니3"),
        Card("위험물 실기", "황린의 ① 보호액 ② 지정수량 ③ 수산화칼륨 수용액과 반응 시 생기는 맹독성 가스", "① 물 (pH 9 정도의 약알칼리성) / ② 20 kg / ③ 포스핀(PH₃)", ""),
        Card("위험물 실기", "칼륨과 이산화탄소의 반응식", "4K + 3CO₂ → 2K₂CO₃ + C", ""),
        Card("위험물 실기", "글리세린과 질산으로 나이트로글리세린을 만드는 반응식 (황산 촉매)", "C₃H₅(OH)₃ + 3HNO₃ → C₃H₅(ONO₂)₃ + 3H₂O", ""),
        Card("위험물 실기", "제2종 분말소화약제(KHCO₃)의 1차 열분해 반응식", "2KHCO₃ → K₂CO₃ + CO₂ + H₂O", ""),
        Card("위험물 실기", "인화칼슘과 물의 반응식", "Ca₃P₂ + 6H₂O → 3Ca(OH)₂ + 2PH₃", ""),
        Card("위험물 실기", "금속의 이온화 경향을 큰 순서대로 (K ~ Au)", "K > Ca > Na > Mg > Al > Zn > Fe > Ni > Sn > Pb > (H) > Cu > Hg > Ag > Pt > Au", "칼카나마 알아철니 주납수 구수은백금"),
        Card("위험물 실기", "o-, m-, p-자일렌의 메틸기 위치", "o-자일렌 : 1,2 위치 / m-자일렌 : 1,3 위치 / p-자일렌 : 1,4 위치", ""),
        Card("위험물 실기", "제1~4종 분말소화약제의 주성분과 적응 화재", "1종 : NaHCO₃ (BC) / 2종 : KHCO₃ (BC) / 3종 : NH₄H₂PO₄ (ABC) / 4종 : KHCO₃ + (NH₂)₂CO (BC)", "1 나트륨 · 2 칼륨 · 3 인산암모늄(ABC) · 4 칼륨+요소"),
        Card("위험물 실기", "질산이 햇빛에 분해되는 반응식", "4HNO₃ → 2H₂O + 4NO₂ + O₂", ""),
        Card("위험물 실기", "간이탱크저장소의 ① 설치할 수 있는 탱크 수 ② 탱크 1개의 용량 ③ 강판 두께", "① 3개 이하 (같은 품질의 위험물 탱크는 2개 이상 불가) / ② 600 L 이하 / ③ 3.2 mm 이상", ""),
        Card("위험물 실기", "옥외탱크저장소 밸브 없는 통기관의 설치 기준 3가지", "지름 30 mm 이상 / 끝부분은 수평면보다 45° 이상 구부려 빗물 침투를 막음 / 인화방지장치(가는 눈 구리망 등) 설치", ""),
        Card("위험물 실기", "제4류 위험물 품명별 인화점 기준 (1기압)", "특수인화물 : 발화점 100 ℃ 이하, 또는 인화점 −20 ℃ 이하이고 비점 40 ℃ 이하 / 제1석유류 : 21 ℃ 미만 / 제2석유류 : 21 ℃ 이상 70 ℃ 미만 / 제3석유류 : 70 ℃ 이상 200 ℃ 미만 / 제4석유류 : 200 ℃ 이상 250 ℃ 미만", "특 −20 · 1석 21 · 2석 70 · 3석 200 · 4석 250"),
        Card("위험물 실기", "아세트산에틸, 에틸렌글리콜, 폼산(의산)의 화학식", "아세트산에틸 : CH₃COOC₂H₅ / 에틸렌글리콜 : C₂H₄(OH)₂ / 폼산 : HCOOH", ""),
        Card("위험물 실기", "탄화칼슘의 ① 지정수량 ② 물과 반응 시 발생 기체 ③ 고온에서 질소와의 반응식", "① 300 kg / ② 아세틸렌(C₂H₂) / ③ CaC₂ + N₂ → CaCN₂ + C", ""),
        Card("위험물 실기", "과산화수소와 하이드라진의 반응식", "2H₂O₂ + N₂H₄ → N₂ + 4H₂O", ""),
        Card("위험물 실기", "적린의 완전 연소 반응식과 생성물의 연기 색", "4P + 5O₂ → 2P₂O₅ / 백색 연기(오산화인)", ""),
        Card("위험물 실기", "물과 반응할 때 발생하는 기체 수소화칼륨, 탄화알루미늄, 탄화리튬, 인화알루미늄, 리튬", "수소화칼륨 : H₂ / 탄화알루미늄 : CH₄ / 탄화리튬 : C₂H₂ / 인화알루미늄 : PH₃ / 리튬 : H₂", ""),
        Card("위험물 실기", "소화설비의 능력단위 소화전용 물통 8 L / 수조 80 L(물통 3개 포함) / 마른모래 50 L(삽 1개 포함)", "물통 8 L : 0.3 / 수조 80 L : 1.5 / 마른모래 50 L : 0.5", ""),
        Card("위험물 실기", "운반용기 수납률: 고체, 액체, 알킬알루미늄", "고체 : 내용적의 95 % 이하 / 액체 : 98 % 이하 (55 ℃에서 누설되지 않도록 공간 확보) / 알킬알루미늄 : 90 % 이하 (50 ℃에서 5 % 이상 공간)", ""),
        Card("위험물 실기", "금속 나트륨과 칼륨의 공통 성질 3가지", "은백색의 무른 경금속 / 물과 반응해 수소를 발생 / 석유(등유·경유) 속에 저장", ""),
        Card("위험물 실기", "지정수량: 과염소산암모늄, 과망가니즈산칼륨, 다이크로뮴산칼륨", "과염소산암모늄 : 50 kg / 과망가니즈산칼륨 : 1,000 kg / 다이크로뮴산칼륨 : 1,000 kg", ""),
        Card("위험물 실기", "판매취급소의 지정수량 배수 기준: 제1종, 제2종", "제1종 : 20배 이하 / 제2종 : 40배 이하", ""),
        Card("위험물 실기", "제조소의 안전거리: 주택, 고압가스시설, 학교·병원, 유형문화재", "주택 : 10 m 이상 / 고압가스시설 : 20 m 이상 / 학교·병원·극장 : 30 m 이상 / 유형문화재·지정문화재 : 50 m 이상", "주거 10 · 가스 20 · 학교 30 · 문화재 50 / 전선 3·5"),
        Card("위험물 실기", "톨루엔을 혼산으로 나이트로화하여 만드는 제5류 위험물의 명칭과 지정수량(제1종)", "트라이나이트로톨루엔(TNT) / 10 kg", ""),
        Card("위험물 실기", "아세톤의 ① 품명 ② 지정수량 ③ 분자량", "① 제4류 제1석유류(수용성) / ② 400 L / ③ 58", ""),
        Card("위험물 실기", "옥내소화전 4개가 설치된 경우 수원의 양 [m³]", "31.2 m³ 이상", ""),
        Card("위험물 실기", "고체 가연물의 연소 형태 4가지와 예", "표면연소 : 목탄·코크스·금속분 / 분해연소 : 목재·종이·석탄 / 증발연소 : 황·나프탈렌·파라핀 / 자기연소 : 제5류 위험물(나이트로셀룰로스 등)", ""),
        Card("위험물 실기", "황린을 공기를 차단하고 약 260 ℃로 가열하면 생기는 동소체", "적린", ""),
        Card("위험물 실기", "제6류 위험물 중 ① 단백질과 크산토프로테인 반응을 하는 물질 ② 증기비중이 약 3.46인 물질", "① 질산 / ② 과염소산", ""),
        Card("위험물 실기", "제1종 분말소화약제(NaHCO₃)의 1차 열분해 반응식", "2NaHCO₃ → Na₂CO₃ + CO₂ + H₂O", ""),
        Card("위험물 실기", "불활성가스 소화약제의 구성: IG-100, IG-55, IG-541", "IG-100 : N₂ 100 % / IG-55 : N₂ 50 %, Ar 50 % / IG-541 : N₂ 52 %, Ar 40 %, CO₂ 8 %", ""),
        Card("위험물 실기", "분자량 158, 흑자색 결정이며 가열하면 산소를 내는 제1류 위험물의 명칭과 분해반응식", "과망가니즈산칼륨(KMnO₄) / 2KMnO₄ → K₂MnO₄ + MnO₂ + O₂", ""),
        Card("위험물 실기", "고정주유설비의 분당 최대 배출량: 휘발유, 경유, 등유 / 이동저장탱크 주입용 고정급유설비", "휘발유 : 50 L 이하 / 경유 : 180 L 이하 / 등유 : 80 L 이하 / 이동저장탱크 주입용 : 300 L 이하", ""),
        Card("위험물 실기", "화재 종류별 표시 색 (A급, B급, C급)", "A급(일반화재) : 백색 / B급(유류화재) : 황색 / C급(전기화재) : 청색", ""),
        Card("위험물 실기", "위험물 운반 차량에 다는 표지의 바탕색과 문자", "바탕 : 흑색 / 문자 : 황색 반사도료로 '위험물'", ""),
        Card("위험물 실기", "위험물 제조소 표지의 크기와 색", "한 변 0.3 m 이상, 다른 한 변 0.6 m 이상인 직사각형 / 백색 바탕에 흑색 문자", ""),
        Card("위험물 실기", "주의사항 게시판의 바탕색과 문자색 화기엄금 / 물기엄금 / 주유중엔진정지", "화기엄금(화기주의) : 적색 바탕, 백색 문자 / 물기엄금 : 청색 바탕, 백색 문자 / 주유중엔진정지 : 황색 바탕, 흑색 문자", "제주화물 : 바탕 백·황·적·청, 문자 흑·흑·백·백 (표지·주유·화기·물기)"),
        Card("위험물 실기", "제1류 위험물 운반용기 주의사항 ① 알칼리금속의 과산화물 ② 그 밖의 것", "① 화기·충격주의, 물기엄금, 가연물접촉주의 / ② 화기·충격주의, 가연물접촉주의", ""),
        Card("위험물 실기", "제2류 위험물 운반용기 주의사항 ① 철분·금속분·마그네슘 ② 인화성고체 ③ 그 밖의 것", "① 화기주의, 물기엄금 / ② 화기엄금 / ③ 화기주의", "금속은 물 조심(화물), 인화성고체만 엄금"),
        Card("위험물 실기", "제3류 위험물 운반용기 주의사항 ① 자연발화성 물질 ② 금수성 물질", "① 화기엄금, 공기접촉엄금 / ② 물기엄금", "자연발화 = 불·공기(화공), 금수성 = 물(물)"),
        Card("위험물 실기", "제4류·제5류·제6류 위험물 운반용기 주의사항", "제4류 : 화기엄금 / 제5류 : 화기엄금, 충격주의 / 제6류 : 가연물접촉주의", "4류 화 · 5류 화충 · 6류 가"),
        Card("위험물 실기", "운반할 때 혼재할 수 있는 위험물 (지정수량 1/10 초과)", "제1류 + 제6류 / 제2류 + 제4류, 제5류 / 제3류 + 제4류 / 제4류 + 제2류, 제3류, 제5류 / 제5류 + 제2류, 제4류", "16 · 245 · 34 (= 423 · 524 · 61)"),
        Card("위험물 실기", "옥외저장소 보유공지 너비 (지정수량 배수별)", "10배 이하 : 3 m 이상 / 10배 초과 20배 이하 : 5 m 이상 / 20배 초과 50배 이하 : 9 m 이상 / 50배 초과 200배 이하 : 12 m 이상 / 200배 초과 : 15 m 이상", "3 · 5 · 9 · 12 · 15"),
        Card("위험물 실기", "위험물 제조소의 보유공지 너비", "지정수량 10배 이하 : 3 m 이상 / 지정수량 10배 초과 : 5 m 이상", ""),
        Card("위험물 실기", "옥외저장탱크 방유제의 ① 높이 ② 안에 둘 수 있는 탱크 수 ③ 용량", "① 0.5 m 이상 3 m 이하 / ② 10기 이하 / ③ 탱크 1기 : 용량의 110 % 이상, 2기 이상 : 최대 탱크 용량의 110 % 이상", ""),
        Card("위험물 실기", "제조소 옥외 위험물취급탱크의 방유제 용량", "탱크 1기 : 탱크 용량의 50 % 이상 / 2기 이상 : 최대 탱크의 50 % + 나머지 탱크 용량 합계의 10 % 이상", ""),
        Card("위험물 실기", "제조소의 옥외 취급탱크 200 m³, 100 m³ 2기에 방유제를 둘 때 필요한 용량", "110 m³ 이상", ""),
        Card("위험물 실기", "옥내저장소 저장창고 바닥면적 한도 ① 유기과산화물 ② 다이크로뮴산염류", "① 1,000 m² 이하 / ② 2,000 m² 이하", ""),
        Card("위험물 실기", "옥내저장소 창의 설치 기준", "바닥면으로부터 2 m 이상 높이 / 하나의 창 면적 0.4 m² 이내 / 창 면적 합계는 그 벽면 면적의 1/80 이내", ""),
        Card("위험물 실기", "제조소 환기설비의 ① 방식 ② 급기구 크기 (바닥면적 150 m²마다 1개)", "① 자연배기방식 / ② 800 cm² 이상", ""),
        Card("위험물 실기", "옥내탱크저장소 탱크 용량 한도와, 메탄올(지정수량 400 L)을 저장할 때 최대 용량", "지정수량의 40배 이하 / 메탄올 : 400 × 40 = 16,000 L", ""),
        Card("위험물 실기", "지하저장탱크를 2기 이상 붙여 설치할 때 상호 간격", "1 m 이상", ""),
        Card("위험물 실기", "지하저장탱크 수압시험 기준", "압력탱크 외 : 70 kPa / 압력탱크 : 최대상용압력의 1.5배 / 각각 10분간 / 기밀시험과 비파괴시험을 함께 하는 방법으로 대신할 수 있음", ""),
        Card("위험물 실기", "이동저장탱크의 ① 칸막이 ② 방파판 ③ 방호틀 두께", "① 3.2 mm 이상 (4,000 L 이하마다 설치) / ② 1.6 mm 이상 / ③ 2.3 mm 이상", ""),
        Card("위험물 실기", "제2종 판매취급소 배합실의 ① 바닥면적 ② 출입구 문턱 높이", "① 6 m² 이상 15 m² 이하 / ② 바닥면으로부터 0.1 m 이상", ""),
        Card("위험물 실기", "위험물 탱크의 공간용적", "탱크 내용적의 5/100 이상 10/100 이하 / 소화설비가 있으면 방출구 아래 0.3 m 이상 1 m 미만 사이 면의 윗부분", "5~10 % 비우기"),
        Card("위험물 실기", "연면적 500 m² 이상인 제조소·일반취급소에 설치해야 하는 경보설비", "자동화재탐지설비", ""),
        Card("위험물 실기", "알코올류의 정의와 제외 기준", "탄소 원자 수 1개부터 3개까지인 포화 1가 알코올 (변성알코올 포함) / 제외 : 알코올 함유량 60 중량% 미만인 수용액 / 제외 : 가연성 액체량 60 중량% 미만이고 인화점·연소점이 에틸알코올 60 중량% 수용액보다 높은 것", ""),
        Card("위험물 실기", "인화성고체의 정의", "고형알코올, 그 밖에 1기압에서 인화점이 40 ℃ 미만인 고체", ""),
        Card("위험물 실기", "동식물유류의 ① 인화점 기준 ② 지정수량", "① 1기압에서 인화점 250 ℃ 미만 / ② 10,000 L", ""),
        Card("위험물 실기", "지정수량: 다이에틸에터, 아이소프로필알코올, 벤젠, 동식물유류", "다이에틸에터 : 50 L / 아이소프로필알코올 : 400 L / 벤젠 : 200 L / 동식물유류 : 10,000 L", ""),
        Card("위험물 실기", "화학식: 피리딘, 아세트산메틸, 폼산메틸, 메틸에틸케톤", "피리딘 : C₅H₅N / 아세트산메틸 : CH₃COOCH₃ / 폼산메틸 : HCOOCH₃ / 메틸에틸케톤 : CH₃COC₂H₅", ""),
        Card("위험물 실기", "화학식: 시안화수소, 다이에틸에터, 에틸알코올, 나이트로벤젠", "시안화수소 : HCN / 다이에틸에터 : C₂H₅OC₂H₅ / 에틸알코올 : C₂H₅OH / 나이트로벤젠 : C₆H₅NO₂", ""),
        Card("위험물 실기", "과산화벤조일의 ① 화학식 ② 분자량 ③ 유별", "① (C₆H₅CO)₂O₂ / ② 242 / ③ 제5류 유기과산화물", ""),
        Card("위험물 실기", "에틸벤젠을 탈수소화해서 얻는 물질의 명칭과 화학식", "스타이렌(스티렌) / C₆H₅CH=CH₂", ""),
        Card("위험물 실기", "분자량 58, 인화점 −37 ℃, 저장할 때 불활성 기체를 봉입하는 특수인화물의 명칭과 화학식", "산화프로필렌 / CH₃CHOCH₂", ""),
        Card("위험물 실기", "물보다 무거운 것을 모두 고르시오. (톨루엔, 에틸렌글리콜, 글리세린, 아세톤, 나이트로벤젠)", "에틸렌글리콜 / 글리세린 / 나이트로벤젠", ""),
        Card("위험물 실기", "산화성고체(제1류)를 모두 고르시오. (산화칼슘, 리튬, 질산암모늄, 과산화나트륨, 과산화벤조일)", "질산암모늄 / 과산화나트륨", ""),
        Card("위험물 실기", "나이트로글리세린의 ① 상온 상태 ② 제조할 때 섞는 산 ③ 이것으로 만드는 화약", "① 액체 / ② 진한 질산, 진한 황산 / ③ 다이너마이트", ""),
        Card("위험물 실기", "제3종 분말소화약제(NH₄H₂PO₄)의 열분해 반응식", "NH₄H₂PO₄ → HPO₃ + NH₃ + H₂O", ""),
        Card("위험물 실기", "알루미늄의 ① 완전연소 반응식 ② 염산과의 반응식", "① 4Al + 3O₂ → 2Al₂O₃ / ② 2Al + 6HCl → 2AlCl₃ + 3H₂", ""),
        Card("위험물 실기", "아연과 ① 물 ② 염산의 반응식", "① Zn + 2H₂O → Zn(OH)₂ + H₂ / ② Zn + 2HCl → ZnCl₂ + H₂", ""),
        Card("위험물 실기", "벤젠의 ① 완전연소 반응식 ② 증기비중", "① 2C₆H₆ + 15O₂ → 12CO₂ + 6H₂O / ② 78 ÷ 29 ≈ 2.69", ""),
        Card("위험물 실기", "아세트알데하이드의 ① 완전연소 반응식 ② 산화하면 ③ 환원하면 생기는 물질", "① 2CH₃CHO + 5O₂ → 4CO₂ + 4H₂O / ② 아세트산(CH₃COOH) / ③ 에틸알코올(C₂H₅OH)", ""),
        Card("위험물 실기", "톨루엔 9.2 g을 완전연소시키는 데 필요한 공기량 [L] (표준상태, 산소 21 %)", "96 L", ""),
        Card("위험물 실기", "이황화탄소 12 kg이 모두 증기로 될 때, 1기압 100 ℃에서의 부피 [L]", "약 4,829 L", ""),
        Card("위험물 실기", "다이에틸에터의 위험도 (연소범위 1.9 ~ 48 %)", "약 24.26", ""),
        Card("위험물 실기", "질산(비중 1.49)의 지정수량 300 kg을 L로 환산", "약 201.34 L", ""),
        Card("위험물 실기", "양쪽이 볼록한 원통형 가로 탱크의 내용적 공식", "V = πr² (L + (L₁ + L₂)/3)", ""),
        Card("위험물 실기", "제4류 위험물 중 운송할 때 위험물안전카드를 휴대해야 하는 품명", "특수인화물 / 제1석유류", ""),
        Card("위험물 실기", "운송책임자의 감독·지원을 받아 운송해야 하는 위험물", "알킬알루미늄 / 알킬리튬 / 이들을 함유하는 위험물", "낄낄 (알킬알루미늄 · 알킬리튬)"),
        Card("위험물 실기", "이동탱크저장소에 접지도선을 설치해야 하는 제4류 위험물", "특수인화물 / 제1석유류 / 제2석유류", "특일이 (특수인화물 · 1석 · 2석) 접지"),
        Card("위험물 실기", "자체소방대 ① 설치 대상 ② 지정수량 24만 배 이상 48만 배 미만일 때 기준", "① 제4류 위험물을 지정수량 3,000배 이상 취급하는 제조소·일반취급소 / ② 화학소방자동차 3대, 자체소방대원 15인", ""),
        Card("위험물 실기", "옥내소화전의 ① 수평거리 ② 개폐밸브·호스접속구 높이", "① 각 부분에서 하나의 호스접속구까지 25 m 이하 / ② 바닥면으로부터 1.5 m 이하", ""),
        Card("위험물 실기", "물분무소화설비의 ① 방사구역 ② 수원의 양", "① 150 m² 이상 (표면적이 150 m² 미만이면 그 면적) / ② 표면적 1 m²당 1분에 20 L 비율로 30분간 방사할 수 있는 양", ""),
        Card("위험물 실기", "운반할 때 덮개 피복 ① 차광성 피복 대상 ② 방수성 피복 대상", "① 제1류, 제3류 자연발화성, 제4류 특수인화물, 제5류, 제6류 / ② 제1류 알칼리금속 과산화물, 제2류 철분·금속분·마그네슘, 제3류 금수성", ""),
        Card("위험물 실기", "주유취급소에서 엔진을 정지시키고 주유해야 하는 위험물의 인화점 기준", "인화점 40 ℃ 미만", ""),
    )
}
