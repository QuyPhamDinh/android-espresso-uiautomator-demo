package com.wdiodemoapp.testshared

/**
 * A test user, with sensible defaults so tests only override the field they
 * care about.  Use [TestData.user] instead of hard-coding credentials in each
 * test class.
 */
data class TestUser(
    val email: String,
    val password: String,
    val repeatPassword: String = password,
    val displayName: String? = null,
)

class TestUserBuilder {
    var email: String = TestData.DEFAULT_EMAIL
    var password: String = TestData.DEFAULT_PASSWORD
    var repeatPassword: String? = null
    var displayName: String? = null

    fun build(): TestUser = TestUser(
        email = email,
        password = password,
        repeatPassword = repeatPassword ?: password,
        displayName = displayName,
    )
}

/**
 * Builders for values shared by more than one test.  Keeping defaults here
 * means a new test can say `TestData.user { password = "short" }` instead of
 * copying the fixture credentials from another test class.
 */
object TestData {
    const val DEFAULT_EMAIL = "test@webdriver.io"
    const val DEFAULT_PASSWORD = "Test1234!"

    fun user(configure: TestUserBuilder.() -> Unit = {}): TestUser =
        TestUserBuilder().apply(configure).build()

    fun invalidEmailUser(): TestUser = user { email = "not-an-email" }

    fun shortPasswordUser(): TestUser = user { password = "short" }

    fun mismatchedPasswordsUser(): TestUser =
        user { repeatPassword = "Different123!" }
}
