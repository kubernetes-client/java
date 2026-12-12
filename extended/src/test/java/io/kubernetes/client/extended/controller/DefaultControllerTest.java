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
package io.kubernetes.client.extended.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import io.kubernetes.client.extended.controller.reconciler.Reconciler;
import io.kubernetes.client.extended.controller.reconciler.Request;
import io.kubernetes.client.extended.controller.reconciler.Result;
import io.kubernetes.client.extended.workqueue.DefaultRateLimitingQueue;
import io.kubernetes.client.extended.workqueue.RateLimitingQueue;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.invocation.InvocationOnMock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.stubbing.Answer;

@ExtendWith(MockitoExtension.class)
class DefaultControllerTest {

  private ExecutorService controllerThead = Executors.newSingleThreadExecutor();
  private RateLimitingQueue<Request> workQueue =
      new DefaultRateLimitingQueue<>(Executors.newSingleThreadExecutor());

  private final int stepCooldownIntervalInMillis = 500;

  /**
   * Asserts that the reconciler does not run within the cooldown interval. The latch is released
   * by the reconciler, so a timed tryAcquire waits on synchronization instead of sleeping, and
   * fails as soon as the reconciler runs.
   */
  private void assertNotReconciledWithinCooldown(Semaphore latch) throws InterruptedException {
    assertThat(latch.tryAcquire(stepCooldownIntervalInMillis, TimeUnit.MILLISECONDS)).isFalse();
  }

  @BeforeEach
  void setUp() {}

  @AfterEach
  void tearDown() {}

  @Mock private Reconciler mockReconciler;

  @Test
  @Timeout(value = 90000, unit = TimeUnit.MILLISECONDS)
  void startingStoppingController() throws InterruptedException {

    DefaultController testController = new DefaultController("", mockReconciler, workQueue);

    testController.setWorkerCount(1);
    testController.setWorkerThreadPool(Executors.newScheduledThreadPool(1));

    Request request1 = new Request("test1");
    final Semaphore latch = new Semaphore(1);
    latch.acquire();
    when(mockReconciler.reconcile(request1))
        .thenAnswer(
            new Answer() {
              public Object answer(InvocationOnMock invocation) {
                latch.release();
                return new Result(false);
              }
            });

    // emit an event when the controller hasn't started
    workQueue.add(request1);
    assertNotReconciledWithinCooldown(latch);
    verify(mockReconciler, times(0)).reconcile(request1);

    controllerThead.submit(testController::run);
    latch.acquire();
    verify(mockReconciler, times(1)).reconcile(request1);

    testController.shutdown();
    Request request2 = new Request("test2");
    // lenient: this stub only runs if the controller wrongly reconciles after shutdown
    lenient()
        .when(mockReconciler.reconcile(request2))
        .thenAnswer(
            new Answer() {
              public Object answer(InvocationOnMock invocation) {
                latch.release();
                return new Result(false);
              }
            });

    // emit an event after the controller has shutdown
    workQueue.add(request2);
    assertNotReconciledWithinCooldown(latch);
    verify(mockReconciler, times(0)).reconcile(request2);
  }

  @Test
  @Timeout(value = 90000, unit = TimeUnit.MILLISECONDS)
  void controllerWontStartBeforeReady() throws InterruptedException {

    Request request1 = new Request("test1");
    final Semaphore latch = new Semaphore(1);

    when(mockReconciler.reconcile(request1))
        .thenAnswer(
            new Answer() {
              public Object answer(InvocationOnMock invocation) {
                latch.release();
                return new Result(false);
              }
            });

    latch.acquire();
    AtomicBoolean ready = new AtomicBoolean(false);
    DefaultController testController =
        new DefaultController("", mockReconciler, workQueue, () -> ready.get());
    testController.setWorkerCount(1);
    testController.setWorkerThreadPool(Executors.newScheduledThreadPool(1));
    testController.setReadyCheckInternal(Duration.ofMillis(100));

    controllerThead.submit(testController::run);

    // emit an event when the controller hasn't been ready
    workQueue.add(request1);
    assertNotReconciledWithinCooldown(latch);

    verify(mockReconciler, times(0)).reconcile(request1);

    ready.set(true);
    latch.acquire();
    verify(mockReconciler, times(1)).reconcile(request1);
  }

  @Test
  @Timeout(value = 90000, unit = TimeUnit.MILLISECONDS)
  void controllerKeepsWorkingWhenReconcilerAbortsWithRuntimeException()
      throws InterruptedException {
    AtomicBoolean aborts = new AtomicBoolean(true);
    AtomicBoolean resumed = new AtomicBoolean(false);
    List<Request> finishedRequests = new ArrayList<>();
    final Semaphore latch = new Semaphore(1);

    // Grab the latch to block until an event is handled once.
    latch.acquire();

    DefaultController testController =
        new DefaultController(
            "",
            new Reconciler() {
              @Override
              public Result reconcile(Request request) {
                try {
                  if (aborts.get()) {
                    throw new RuntimeException("Oops!!");
                  }
                  resumed.set(true);
                  finishedRequests.add(request);
                  return new Result(false);
                } finally {
                  latch.release();
                }
              }
            },
            workQueue);
    testController.setWorkerCount(1);
    testController.setWorkerThreadPool(Executors.newScheduledThreadPool(1));

    controllerThead.submit(testController::run);

    Request request1 = new Request("test1");
    workQueue.add(request1);
    latch.acquire();

    aborts.set(false);
    // emit another event, the previous one has been backoff'd
    Request request2 = new Request("test2");
    workQueue.add(request2);
    latch.acquire();
    testController.shutdown();

    assertThat(resumed).isTrue();
    assertThat(finishedRequests).isNotEmpty();
  }
}
