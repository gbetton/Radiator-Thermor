package com.thermor.radiator.core.network

/** Base URL of the Atlantic API, which manages Cozytouch accounts. */
const val ATLANTIC_API_URL = "https://apis.groupe-atlantic.com/"

/**
 * OAuth client credentials of the Cozytouch app, already Base64-encoded. They identify the app, not the
 * user: they ship in every copy of the Cozytouch app and in open source clients such as pyoverkiz, so
 * they are not a secret.
 */
const val COZYTOUCH_CLIENT_CREDENTIALS = "Q3RfMUpWeVRtSUxYOEllZkE3YVVOQmpGblpVYToyRWNORHpfZHkzNDJVSnFvMlo3cFNKTnZVdjBh"
