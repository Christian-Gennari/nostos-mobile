package page.nostos.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Test
import page.nostos.app.R
import page.nostos.shared.protocol.NostosError
import page.nostos.shared.server.ServerAddressError

class ErrorHelpTest {
    @Test
    fun everyNostosErrorHasPlainTextHelpIncludingLocalFailure() {
        assertEquals(
            HelpText(R.string.error_offline_title, R.string.error_offline_body),
            errorHelp(NostosError.Offline()),
        )
        assertEquals(
            HelpText(R.string.error_not_found_title, R.string.error_not_found_body),
            errorHelp(NostosError.NotFound()),
        )
        assertEquals(
            HelpText(R.string.error_not_found_title, R.string.error_not_found_body),
            errorHelp(NostosError.ServerError(404)),
        )
        assertEquals(
            HelpText(R.string.error_timeout_title, R.string.error_timeout_body),
            errorHelp(NostosError.Timeout()),
        )
        assertEquals(
            HelpText(R.string.error_untrusted_cert_title, R.string.error_untrusted_cert_body),
            errorHelp(NostosError.UntrustedCertificate()),
        )
        assertEquals(
            HelpText(R.string.error_not_nostos_title, R.string.error_not_nostos_body),
            errorHelp(NostosError.NotANostosServer),
        )
        assertEquals(
            HelpText(R.string.error_too_old_title, R.string.error_too_old_body),
            errorHelp(NostosError.ServerTooOld()),
        )
        assertEquals(
            HelpText(R.string.error_unauthorised_title, R.string.error_unauthorised_body),
            errorHelp(NostosError.Unauthorised),
        )
        assertEquals(
            HelpText(R.string.error_forbidden_title, R.string.error_forbidden_body),
            errorHelp(NostosError.Forbidden),
        )
        assertEquals(
            HelpText(R.string.error_rate_limited_title, R.plurals.error_rate_limited_body, "7", 7),
            errorHelp(NostosError.RateLimited(retryAfterSeconds = 7)),
        )
        assertEquals(
            HelpText(R.string.error_rate_limited_title, R.string.error_rate_limited_body_soon),
            errorHelp(NostosError.RateLimited()),
        )
        assertEquals(
            HelpText(R.string.error_server_title, R.string.error_server_body),
            errorHelp(NostosError.ServerError(500)),
        )
        assertEquals(
            HelpText(R.string.error_malformed_title, R.string.error_malformed_body),
            errorHelp(NostosError.MalformedAnswer()),
        )
        assertEquals(
            HelpText(R.string.error_insecure_title, R.string.error_insecure_body, "example.com"),
            errorHelp(NostosError.InsecureAddress("example.com")),
        )
        assertEquals(
            HelpText(R.string.error_local_title, R.string.error_local_body),
            errorHelp(NostosError.LocalFailure()),
        )
        assertEquals("Something went wrong on this phone", NostosError.LocalFailure().message)
    }

    @Test
    fun everyAddressErrorHasPlainTextHelp() {
        assertEquals(
            HelpText(R.string.error_address_blank, R.string.error_address_blank),
            addressErrorHelp(ServerAddressError.BlankInput),
        )
        assertEquals(
            HelpText(R.string.error_address_scheme, R.string.error_address_scheme),
            addressErrorHelp(ServerAddressError.UnsupportedScheme("ftp")),
        )
        assertEquals(
            HelpText(R.string.error_address_userinfo, R.string.error_address_userinfo),
            addressErrorHelp(ServerAddressError.UserInfoNotAllowed),
        )
        assertEquals(
            HelpText(R.string.error_address_host, R.string.error_address_host),
            addressErrorHelp(ServerAddressError.InvalidHost),
        )
        assertEquals(
            HelpText(R.string.error_address_port, R.string.error_address_port),
            addressErrorHelp(ServerAddressError.InvalidPort),
        )
        assertEquals(
            HelpText(
                R.string.error_address_public_http,
                R.string.error_address_public_http,
                "nostos.example.com",
            ),
            addressErrorHelp(ServerAddressError.InsecurePublicHost("nostos.example.com")),
        )
    }
}
