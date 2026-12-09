package org.folio.entitlement.service.flow;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.folio.entitlement.support.TestValues.singleThreadFlowEngine;
import static org.folio.flow.model.ExecutionStatus.CANCELLED;
import static org.folio.flow.model.ExecutionStatus.FAILED;

import java.util.concurrent.atomic.AtomicInteger;
import org.folio.flow.api.Flow;
import org.folio.flow.api.Stage;
import org.folio.flow.api.StageContext;
import org.folio.flow.model.FlowExecutionStrategy;
import org.folio.test.types.UnitTest;
import org.junit.jupiter.api.Test;

/**
 * Pins the flow-engine behaviour the optional-hint ordering relies on: when an ordered-first provider fails, the
 * consumer stage that is ordered after it is skipped and never executed, under both error strategies.
 */
@UnitTest
class HintedOrderingFailureBehaviourTest {

  @Test
  void execute_negative_failedProviderSkipsConsumerAndCancelsEarlierStages() {
    var earlier = new RecordingStage("earlier", false);
    var provider = new RecordingStage("provider", true);
    var consumer = new RecordingStage("consumer", false);
    var flow = flow(FlowExecutionStrategy.CANCEL_ON_ERROR, earlier, provider, consumer);
    var flowEngine = singleThreadFlowEngine("hint-failure-cancel", false);

    assertThatThrownBy(() -> flowEngine.execute(flow)).hasMessageContaining("stage 'provider' failed");

    assertThat(consumer.executions()).isZero();
    assertThat(earlier.cancellations()).isEqualTo(1);
    assertThat(flowEngine.getFlowStatus(flow)).isEqualTo(CANCELLED);
  }

  @Test
  void execute_negative_failedProviderSkipsConsumerAndKeepsEarlierStages() {
    var earlier = new RecordingStage("earlier", false);
    var provider = new RecordingStage("provider", true);
    var consumer = new RecordingStage("consumer", false);
    var flow = flow(FlowExecutionStrategy.IGNORE_ON_ERROR, earlier, provider, consumer);
    var flowEngine = singleThreadFlowEngine("hint-failure-ignore", false);

    assertThatThrownBy(() -> flowEngine.execute(flow)).hasMessageContaining("stage 'provider' failed");

    assertThat(consumer.executions()).isZero();
    assertThat(earlier.cancellations()).isZero();
    assertThat(flowEngine.getFlowStatus(flow)).isEqualTo(FAILED);
  }

  private static Flow flow(FlowExecutionStrategy strategy, RecordingStage... stages) {
    var builder = Flow.builder().id("flow-" + strategy).executionStrategy(strategy);
    for (var stage : stages) {
      builder.stage(stage);
    }
    return builder.build();
  }

  private static final class RecordingStage implements Stage<StageContext> {

    private final String id;
    private final boolean failing;
    private final AtomicInteger executions = new AtomicInteger();
    private final AtomicInteger cancellations = new AtomicInteger();

    private RecordingStage(String id, boolean failing) {
      this.id = id;
      this.failing = failing;
    }

    @Override
    public void execute(StageContext context) {
      executions.incrementAndGet();
      if (failing) {
        throw new IllegalStateException(id + " failed");
      }
    }

    @Override
    public void cancel(StageContext context) {
      cancellations.incrementAndGet();
    }

    @Override
    public String getId() {
      return id;
    }

    int executions() {
      return executions.get();
    }

    int cancellations() {
      return cancellations.get();
    }
  }
}
