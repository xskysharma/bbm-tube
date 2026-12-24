package com.streamtube.app.data.net

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.streamtube.app.data.account.SecureStore
import okhttp3.Authenticator
import okhttp3.Credentials
import java.net.PasswordAuthentication

/** The proxy's user name and password: encrypted like the sign-in, and in no backup. */
class ProxyLogin(private val store: SecureStore) {
    var user by mutableStateOf("")
        private set
    var password by mutableStateOf("")
        private set

    init { load() }

    private fun load() {
        val text = store.read() ?: return
        user = text.substringBefore('\n')
        password = text.substringAfter('\n', "")
        apply()
    }

    fun set(user: String = this.user, password: String = this.password) {
        this.user = user.replace("\n", "")
        this.password = password.replace("\n", "")
        store.write(if (this.user.isEmpty() && this.password.isEmpty()) null else this.user + "\n" + this.password)
        apply()
    }

    private fun apply() {
        NetworkOptions.proxyUser = user
        NetworkOptions.proxyPassword = password
    }
}

/** Answers an HTTP proxy that asks who is calling; once, so a wrong password doesn't loop. */
internal val ProxyAuthenticator = Authenticator { _, response ->
    if (NetworkOptions.proxyUser.isEmpty() || response.request.header("Proxy-Authorization") != null) null
    else response.request.newBuilder().header("Proxy-Authorization", Credentials.basic(NetworkOptions.proxyUser, NetworkOptions.proxyPassword, Charsets.UTF_8)).build()
}

/** Java asks this for a SOCKS proxy's login. Only the app's own proxy ever gets it. */
internal object SocksAuthenticator : java.net.Authenticator() {
    override fun getPasswordAuthentication(): PasswordAuthentication? =
        if (NetworkOptions.proxyType == "socks" && NetworkOptions.proxyUser.isNotEmpty() && requestingPort == NetworkOptions.proxyPort && requestingProtocol.orEmpty().startsWith("SOCKS", true) &&
            (requestingHost ?: requestingSite?.hostName).equals(NetworkOptions.proxyHost, true)
        ) PasswordAuthentication(NetworkOptions.proxyUser, NetworkOptions.proxyPassword.toCharArray()) else null
}
