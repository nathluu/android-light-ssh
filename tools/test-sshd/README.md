# Test sshd

Disposable OpenSSH server for the end-to-end tests in `app/src/test/.../ssh/JschSshClientE2ETest.kt`.

```sh
tools/test-sshd/run.sh            # build + start on 127.0.0.1:2222
LIGHTSSH_E2E=1 ./gradlew :app:testDebugUnitTest
tools/test-sshd/run.sh stop
```

User `tester`, password `tester-pass`; `authorized_keys` holds the throwaway fixture keys from
`app/src/test/resources/keys/`. Bound to localhost only. Without `LIGHTSSH_E2E=1` the E2E tests are skipped.
