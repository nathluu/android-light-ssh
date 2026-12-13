# Throwaway OpenSSH server for Light SSH end-to-end tests. Never expose beyond localhost.
FROM alpine:3.22
RUN apk add --no-cache openssh bash \
 && adduser -D -s /bin/bash tester \
 && echo 'tester:tester-pass' | chpasswd \
 && ssh-keygen -A
COPY authorized_keys /home/tester/.ssh/authorized_keys
RUN chown -R tester:tester /home/tester/.ssh && chmod 700 /home/tester/.ssh && chmod 600 /home/tester/.ssh/authorized_keys \
 && printf '%s\n' \
    'PasswordAuthentication yes' \
    'KbdInteractiveAuthentication no' \
    'PubkeyAuthentication yes' \
    'PermitRootLogin no' \
    'AllowUsers tester' \
    'HostKey /etc/ssh/ssh_host_ed25519_key' \
    'HostKey /etc/ssh/ssh_host_rsa_key' \
    'HostKey /etc/ssh/ssh_host_ecdsa_key' \
    > /etc/ssh/sshd_config.d/lightssh-test.conf
EXPOSE 22
CMD ["/usr/sbin/sshd", "-D", "-e"]
