/*
Copyright 2026 The Kubernetes Authors.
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
package io.kubernetes.client.openapi;

import static org.assertj.core.api.Assertions.assertThat;

import io.kubernetes.client.custom.Quantity;
import io.kubernetes.client.openapi.models.V1PodSpec;
import org.junit.jupiter.api.Test;

class V1PodSpecTest {

  @Test
  void overheadDefaultsToNullAndOmittedFromJson() {
    V1PodSpec podSpec = new V1PodSpec();
    assertThat(podSpec.getOverhead()).isNull();
    assertThat(podSpec.toJson()).doesNotContain("\"overhead\"");
  }

  @Test
  void putOverheadItemInitializesMapAndSerializes() {
    V1PodSpec podSpec = new V1PodSpec().putOverheadItem("cpu", Quantity.fromString("250m"));
    assertThat(podSpec.getOverhead()).containsKey("cpu");
    assertThat(podSpec.toJson()).contains("\"overhead\"");
  }
}
