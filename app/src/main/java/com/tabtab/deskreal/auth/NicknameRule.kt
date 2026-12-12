package com.tabtab.deskreal.auth

/**
 * 닉네임 규칙. 닉네임 소문자가 nicknames 문서 ID로 쓰이므로 쓸 수 있는 글자를 제한한다.
 * (문서 ID에는 / 를 못 쓰고, . 이나 .. 도 안 됨)
 */
object NicknameRule {
    const val MESSAGE = "Nicknames can be 2-12 characters: Korean or English letters, numbers, and _ only."

    private val pattern = Regex("^[가-힣a-zA-Z0-9_]{2,12}$")

    fun isValid(nickname: String): Boolean = pattern.matches(nickname)
}
