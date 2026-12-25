# Security

## Supported versions

Only the newest release gets fixes. The app offers it by itself once a day, or under Settings, About.

## Report a problem

Please report privately, so that it can be fixed before it is widely known: open the repository's **Security** tab and choose **Report a vulnerability**. If that button isn't there, open an issue that says only that you have found a security problem, without the details.

Say which version you use, what happens, and how to repeat it. Please leave out passwords, cookies and other private data.

## Check a download

Each release has a `SHA256SUMS.txt` file:

    sha256sum -c SHA256SUMS.txt

Official APKs are signed with the certificate that has this SHA-256 fingerprint:

    ffa386eedfb46e2431ec1b3be727c57a66ee3ecbf636c5b4039051adb5edb5ba

    apksigner verify --print-certs BBM-Tube-1.0.5.apk
