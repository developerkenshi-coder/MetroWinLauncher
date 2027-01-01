package com.metrowin.launcher.data

/**
 * The SHA-256 of the certificate MetroGram is signed with, in hex (colons and case do not matter): the only key the launcher
 * accepts for the APK it downloads. Empty means the install is refused ("the signing key of MetroGram is not set up in the launcher yet").
 * Where the value comes from and how to set it: docs/progetti/metrogram.md.
 */
const val METROGRAM_CERT_SHA256 = "2dd31d49786c875b3387f3d132494a57ff42ced6c47ec8622726f8d202d809ee"
