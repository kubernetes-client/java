/*
Copyright 2020 The Kubernetes Authors.
Licensed under the Apache License, Version 2.0 (the "License");
you may not use this file except in compliance with the License.
You may obtain a copy of the License at
http://www.apache.org/licenses/LICENSE-2.0
Unless required by applicable law or agreed to in writing, software
distributed under the License is distributed on an "AS IS" BASIS,
WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
See the License for the specific language governing permissions and
limitations under the License.
*/
package io.kubernetes.client.util;

import static org.assertj.core.api.Assertions.assertThat;

import io.kubernetes.client.util.authenticators.Authenticator;
import java.io.FileReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Tests for the KubeConfigConfig helper class */
class KubeConfigTest {

  public static String KUBECONFIG_TOKEN =
      "apiVersion: v1\n"
          + "clusters:\n"
          + "- cluster:\n"
          + "    server: http://kubeconfig.dir.com\n"
          + "  name: foo\n"
          + "users:\n"
          + "- user:\n"
          + "   token: foobaz\n"
          + "  name: foo\n"
          + "contexts:\n"
          + "- context:\n"
          + "    cluster: foo\n"
          + "    namespace: some_namespace\n"
          + "    user: foo\n"
          + "  name: foo-context\n"
          + "current-context: foo-context\n";

  @Test
  void token() {
    KubeConfig config = KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_TOKEN));
    assertThat("foobaz").isEqualTo(config.getCredentials().get(KubeConfig.CRED_TOKEN_KEY));
  }

  @Test
  void tokenFile(@TempDir Path tempDir) throws IOException {
    String token = "flubble";
    Path tokenFile = Files.createTempFile(tempDir, "token-file", ".txt");
    Files.write(tokenFile, token.getBytes(StandardCharsets.UTF_8));

    String replace = KUBECONFIG_TOKEN.replace("foobaz", tokenFile.toString());
    replace = replace.replace("token:", "tokenFile:");
    KubeConfig config = KubeConfig.loadKubeConfig(new StringReader(replace));
    assertThat(token).isEqualTo(config.getCredentials().get(KubeConfig.CRED_TOKEN_KEY));
  }

  @Test
  void namespace() {
    KubeConfig config = KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_TOKEN));
    assertThat("some_namespace").isEqualTo(config.getNamespace());
  }

  @Test
  void nullNamespace() {
    KubeConfig config = KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_FAKE));
    assertThat(config.getNamespace()).isNull();
  }

  static class FakeAuthenticator implements Authenticator {
    public String token;
    public String refresh;
    public boolean expired;

    public String getName() {
      return "fake";
    }

    public String getToken(Map<String, Object> config) {
      return (String) config.get("access-token");
    }

    public boolean isExpired(Map<String, Object> config) {
      return expired;
    }

    public Map<String, Object> refresh(Map<String, Object> config) {
      config.put("access-token", token);
      config.put("refresh-token", refresh);
      return config;
    }
  }

  public static String KUBECONFIG_FAKE =
      "apiVersion: v1\n"
          + "contexts:\n"
          + "- context:\n"
          + "    user: fake-cluster\n"
          + "  name: foo-context\n"
          + "current-context: foo-context\n"
          + "users:\n"
          + "- name: fake-cluster\n"
          + "  user:\n"
          + "    auth-provider:\n"
          + "      config:\n"
          + "        access-token: fake-token\n"
          + "      name: fake\n";

  @Test
  void refreshToken() {
    FakeAuthenticator fake = new FakeAuthenticator();
    KubeConfig.registerAuthenticator(fake);

    KubeConfig config = KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_FAKE));

    fake.expired = true;
    fake.token = "someNewToken";
    fake.refresh = "refreshToken";

    Map<String, String> credentials = config.getCredentials();
    assertThat(fake.token).isEqualTo(credentials.get(KubeConfig.CRED_TOKEN_KEY));
  }

  private static final String KUBECONFIG_EXEC =
      "apiVersion: v1\n"
          + "current-context: c\n"
          + "contexts:\n"
          + "- name: c\n"
          + "  context:\n"
          + "    user: u\n"
          + "users:\n"
          + "- name: u\n"
          + "  user:\n"
          + "    exec:\n"
          + "      apiVersion: client.authentication.k8s.io/v1beta1\n"
          + "      command: echo\n"
          + "      args:\n"
          + "        - >-\n"
          + "          {\"apiVersion\": \"client.authentication.k8s.io/v1beta1\", \"kind\": \"ExecCredential\", \"status\": {\"token\": \"abc123\"}}\n";

  @Test
  void execCredentials(@TempDir Path tempDir) throws Exception{
    // TODO: test exec on Windows
    if (System.getProperty("os.name").contains("Windows")) {
      return;
    }
    KubeConfig kc = KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_EXEC));
    kc.setFile(Files.createTempFile(tempDir, "junit", ".txt").toFile()); // just making sure it is ignored
    assertThat(kc.getCredentials()).containsEntry(KubeConfig.CRED_TOKEN_KEY, "abc123");
  }

  @Test
  void execCredentialsAlpha1() {
    // TODO: test exec on Windows
    if (System.getProperty("os.name").contains("Windows")) {
      return;
    }
    KubeConfig kc =
        KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_EXEC.replace("v1beta1", "v1alpha1")));
    assertThat(kc.getCredentials()).containsEntry(KubeConfig.CRED_TOKEN_KEY, "abc123");
  }

  @Test
  void execCredentialsV1() {
    // TODO: test exec on Windows
    if (System.getProperty("os.name").contains("Windows")) {
      return;
    }
    KubeConfig kc =
        KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_EXEC.replace("v1beta1", "v1")));
    assertThat(kc.getCredentials()).containsEntry(KubeConfig.CRED_TOKEN_KEY, "abc123");
  }

  private static final String KUBECONFIG_EXEC_ENV =
      "apiVersion: v1\n"
          + "current-context: c\n"
          + "contexts:\n"
          + "- name: c\n"
          + "  context:\n"
          + "    user: u\n"
          + "users:\n"
          + "- name: u\n"
          + "  user:\n"
          + "    exec:\n"
          + "      apiVersion: client.authentication.k8s.io/v1beta1\n"
          + "      command: sh\n"
          + "      env:\n"
          + "        - name: TOK\n"
          + "          value: abc\n"
          + "      args:\n"
          + "        - -c\n"
          + "        - >-\n"
          + "          echo '{\"apiVersion\": \"client.authentication.k8s.io/v1beta1\", \"kind\": \"ExecCredential\", \"status\": {\"token\": \"'$TOK'123\"}}'\n";

  @Test
  void execCredentialsEnv() {
    // TODO: test exec on Windows
    if (System.getProperty("os.name").contains("Windows")) {
      return;
    }

    KubeConfig kc = KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_EXEC_ENV));
    assertThat(kc.getCredentials()).containsEntry(KubeConfig.CRED_TOKEN_KEY, "abc123");
  }

  private static final String KUBECONFIG_EXEC_BASEDIR =
      "apiVersion: v1\n"
          + "current-context: c\n"
          + "contexts:\n"
          + "- name: c\n"
          + "  context:\n"
          + "    user: u\n"
          + "users:\n"
          + "- name: u\n"
          + "  user:\n"
          + "    exec:\n"
          + "      apiVersion: client.authentication.k8s.io/v1beta1\n"
          + "      command: ./bin/authenticate\n";

  private static final String AUTH_SCRIPT =
      "#!/bin/sh\n"
          + "echo '{\"apiVersion\": \"client.authentication.k8s.io/v1beta1\", \"kind\": \"ExecCredential\", \"status\": {\"token\": \"abc123\"}}'\n";

  @Test
  void execCredentialsBasedir(@TempDir Path tempDir) throws Exception {
    // TODO: test exec on Windows
    if (System.getProperty("os.name").contains("Windows")) {
      return;
    }

    Path config = tempDir.resolve(".kubeconfig");
    Files.writeString(config, KUBECONFIG_EXEC_BASEDIR);

    Path bindir = Files.createDirectory(tempDir.resolve("bin"));
    Path script = bindir.resolve("authenticate");
    Files.writeString(script, AUTH_SCRIPT);
    script.toFile().setExecutable(true);

    try (FileReader reader = new FileReader(config.toFile())) {
      KubeConfig kc = KubeConfig.loadKubeConfig(reader);
      kc.setFile(config.toFile());
      assertThat(kc.getCredentials()).containsEntry(KubeConfig.CRED_TOKEN_KEY, "abc123");
    }
  }

  private static final String KUBECONFIG_EXEC_CERTIFICATE =
      "apiVersion: v1\n"
          + "current-context: c\n"
          + "contexts:\n"
          + "- name: c\n"
          + "  context:\n"
          + "    user: u\n"
          + "users:\n"
          + "- name: u\n"
          + "  user:\n"
          + "    exec:\n"
          + "      apiVersion: client.authentication.k8s.io/v1beta1\n"
          + "      command: echo\n"
          + "      args:\n"
          + "        - >-\n"
          + "          {\"kind\":\"ExecCredential\",\"apiVersion\":\"client.authentication.k8s.io/v1beta1\", \"status\":{\"clientCertificateData\":\"cert\",\"clientKeyData\":\"key\"}}";

  @Test
  void execCredentialsCertificate() {
    // TODO: test exec on Windows
    if (System.getProperty("os.name").contains("Windows")) {
      return;
    }
    KubeConfig kc = KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_EXEC_CERTIFICATE));
    assertThat(kc.getCredentials()).containsEntry(KubeConfig.CRED_CLIENT_CERTIFICATE_DATA_KEY, "cert");
    assertThat(kc.getCredentials()).containsEntry(KubeConfig.CRED_CLIENT_KEY_DATA_KEY, "key");
    assertThat(kc.getCredentials().get(KubeConfig.CRED_TOKEN_KEY)).isNull();
  }

  @Test
  void tlsServerName() {
    String configWithTlsServerName =
        "apiVersion: v1\n"
            + "clusters:\n"
            + "- cluster:\n"
            + "    server: https://192.168.1.1:6443\n"
            + "    tls-server-name: my-cluster.example.com\n"
            + "    certificate-authority-data: dGVzdAo=\n"
            + "  name: test-cluster\n"
            + "users:\n"
            + "- user:\n"
            + "    token: test-token\n"
            + "  name: test-user\n"
            + "contexts:\n"
            + "- context:\n"
            + "    cluster: test-cluster\n"
            + "    user: test-user\n"
            + "  name: test-context\n"
            + "current-context: test-context\n";

    KubeConfig config = KubeConfig.loadKubeConfig(new StringReader(configWithTlsServerName));
    assertThat("my-cluster.example.com").isEqualTo(config.getTlsServerName());
  }

  @Test
  void tlsServerNameNotPresent() {
    KubeConfig config = KubeConfig.loadKubeConfig(new StringReader(KUBECONFIG_TOKEN));
    assertThat(config.getTlsServerName()).isNull();
  }
}
