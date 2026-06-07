package com.nuanban.app.data

// 测试替身：内存实现，供本测试与 ViewModel 测试复用
class FakeCredentialStore(private var current: Credentials? = null) : CredentialStore {
    override suspend fun load(): Credentials? = current
    override suspend fun save(c: Credentials) { current = c }
    override suspend fun clear() { current = null }
}
