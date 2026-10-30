# Facebook → Instagram SSO on patched builds

The installed Facebook 584.0.0.51.56 and Instagram 453.0.0.55.79 use the same
Morphe signing key. Meta signs these apps with different certificates.

Two code paths previously disagreed about that:

1. Facebook's `FacebookSignature.originalSigners` admitted same-key Messenger/Lite
   callers, but deliberately excluded Instagram because answering Facebook's Meta
   certificate for Instagram would be wrong. It now admits the exact Instagram package
   only after the existing real-current-key and Binder caller checks, and answers the
   original Instagram signing lineage. A caller in another Android user is refused.
2. Instagram's native `UnifiedSsoLoginUtil` chooses `UserValuesProvider` when Android
   says both apps have the same signing key. Stock Facebook/Instagram instead choose
   `FirstPartyUserValuesProvider`. The restore-trust patch now routes only this branch
   through `InstagramSignature.facebookSsoProvider`. For the exact Facebook package,
   in the same Android user, signed with this re-signed Instagram's current key, it
   chooses the native first-party provider used by the stock pair. Unknown or different
   keys, Meta-signed installs, other apps and unreadable records retain the native choice.

The native provider validation, account lookup, linked-account selection, login request,
2FA and session handling remain in Meta's code. No session/token is copied into an
extension setting or supplied by the patch. No UI button is fabricated.

The bytecode match uses the preserved SSO session-info type, both provider literals,
`UnifiedSsoLoginUtil` and `PackageManager.checkSignatures`. It requires the exact three
static arguments before replacing the one same-key provider literal. The injected
range call preserves high parameter registers, result register and incoming labels.
A changed or ambiguous shape stops patching with a reason.

## Validation

- `apps/facebook/scripts/test-local-sso.py`: family caller identity and certificates.
- `apps/instagram/scripts/test-local-sso.py`: original signer rules and provider routing.
- `apps/instagram/scripts/VerifySsoPatch.java`: high registers, branch labels and changed-shape rejection.
- Patch the stock Facebook and Instagram APKs with the combined MPP, then verify the
  injected method and shipped DEX helpers.

Both apps need to be patched again and signed with the same existing Morphe key.
This is a code-level repair; an actual linked-account login still requires validation
against the user's account and current Meta response. Do not claim successful login
based only on compilation or APK patching.
