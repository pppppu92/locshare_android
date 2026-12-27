package com.pppppu92.locshare.network

/** GAS との通信結果。実行数の超過は、他の失敗と待ち方や案内が異なるため区別する */
enum class GasResult {
    OK,

    /** 同時実行数や短時間の呼び出し回数の超過。少し待てば回復する */
    BUSY,

    /** 1 日の割り当ての超過。最初の実行から 24 時間後まで回復しないことがある */
    QUOTA,

    /** 通信・設定・スクリプトなど、その他の失敗 */
    ERROR,
}

// GAS のエラー文はスクリプト所有者の言語で返ることがあるため、英語と日本語の両方を調べる
// "too many times" は短時間の超過にも含まれるため、必ず BUSY を先に判定する
private val BUSY_PATTERN = Regex(
    "in a short time|per second|simultaneous|lock timeout|too many requests|同時に実行|同時実行|短時間に",
    RegexOption.IGNORE_CASE
)
private val QUOTA_PATTERN = Regex(
    "too much computer time|too many times|quota exceeded|回数が多すぎ|1\\s*日に[^<]*(多すぎ|超え)",
    RegexOption.IGNORE_CASE
)

/**
 * 失敗した応答の原因を、HTTP ステータスと本文から判定する
 * GAS はスクリプトの例外を HTTP 200 の HTML で返すため、本文の文言も調べる
 */
fun classifyGasFailure(httpCode: Int, body: String?): GasResult = when {
    body != null && BUSY_PATTERN.containsMatchIn(body) -> GasResult.BUSY
    body != null && QUOTA_PATTERN.containsMatchIn(body) -> GasResult.QUOTA
    httpCode == 429 -> GasResult.BUSY
    else -> GasResult.ERROR
}

/**
 * ログに残すエラー文。HTML のエラーページだけを対象にし、タグを除いて先頭のみ返す
 * (JSON の本文はメンバーの位置を含みうるため、ログに残さない)
 */
fun gasErrorSummary(body: String?): String {
    if (body == null || !body.trimStart().startsWith("<")) return "(not HTML)"
    return body
        .replace(Regex("(?is)<(style|script)\\b.*?</\\1>"), " ")
        .replace(Regex("<[^>]*>"), " ")
        .replace(Regex("\\s+"), " ")
        .trim()
        .take(300)
}
