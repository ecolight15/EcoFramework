package jp.minecraftuser.ecoframework;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.lang.reflect.Field;
import java.util.HashMap;
import java.util.logging.Logger;
import jp.minecraftuser.ecoframework.async.AsyncFrame;
import org.bukkit.Bukkit;
import org.bukkit.Server;
import org.bukkit.plugin.PluginManager;
import org.bukkit.scheduler.BukkitScheduler;
import org.bukkit.scheduler.BukkitTask;
import org.junit.Before;
import org.junit.Test;

public class TimerFrameTest {
    private PluginFrame plugin;

    @Before
    public void setUp() {
        plugin = mock(PluginFrame.class);
        when(plugin.getLogger()).thenReturn(Logger.getLogger("TimerFrameTest"));
    }

    /** 未スケジュールの場合はcancelを呼び出さず、後処理を実行する。 */
    @Test
    public void skipsUnscheduledTimer() {
        RecordingTimer timer = new RecordingTimer(plugin);
        timer.cancelIfScheduled();
        assertEquals(0, timer.cancelCount);
        assertEquals(1, timer.unscheduledCount);
    }

    /** スケジュール済みの場合は継承先のcancelを呼び出す。 */
    @Test
    public void cancelsScheduledTimer() {
        RecordingTimer timer = new RecordingTimer(plugin);
        timer.scheduled = true;
        timer.cancelIfScheduled();
        assertEquals(1, timer.cancelCount);
        assertEquals(0, timer.unscheduledCount);
    }

    /** キャンセル自体のエラーは未スケジュールとして扱わない。 */
    @Test
    public void propagatesCancellationFailure() {
        RecordingTimer timer = new RecordingTimer(plugin);
        timer.scheduled = true;
        timer.failOnCancel = true;
        IllegalStateException error = assertThrows(IllegalStateException.class, timer::cancelIfScheduled);
        assertEquals("cancel failed", error.getMessage());
    }

    /** BukkitRunnableで実際に登録したタスクもキャンセルされる。 */
    @Test
    public void cancelsTaskScheduledThroughBukkitRunnable() throws Exception {
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        BukkitTask task = mock(BukkitTask.class);
        TimerFrame timer = new TimerFrame(plugin, "scheduled") {
            @Override
            public void run() {
            }
        };
        when(server.getScheduler()).thenReturn(scheduler);
        when(scheduler.runTaskTimer(plugin, (Runnable) timer, 1L, 2L)).thenReturn(task);
        when(task.getTaskId()).thenReturn(30);

        Field serverField = Bukkit.class.getDeclaredField("server");
        serverField.setAccessible(true);
        Object previous = serverField.get(null);
        serverField.set(null, server);
        try {
            timer.runTaskTimer(plugin, 1L, 2L);
            timer.cancelIfScheduled();
            verify(scheduler).cancelTask(30);
        } finally {
            serverField.set(null, previous);
        }
    }

    /** プラグイン停止時に未スケジュールのタイマーがあっても後処理が継続する。 */
    @Test
    public void disableContinuesPastUnscheduledTimer() throws Exception {
        Server server = mock(Server.class);
        PluginManager pluginManager = mock(PluginManager.class);
        when(server.getPluginManager()).thenReturn(pluginManager);
        plugin.refMap = new HashMap<>();
        plugin.otherMap = new HashMap<>();
        plugin.plgMap = new HashMap<>();
        plugin.dbMap = new HashMap<>();
        plugin.timerMap = new HashMap<>();
        plugin.log = Logger.getLogger("TimerFrameTest");
        plugin.manager = mock(ManagerFrame.class);
        RecordingTimer timer = new RecordingTimer(plugin);
        plugin.timerMap.put("test", timer);
        doCallRealMethod().when(plugin).disable();

        Field serverField = Bukkit.class.getDeclaredField("server");
        serverField.setAccessible(true);
        Object previous = serverField.get(null);
        serverField.set(null, server);
        try {
            plugin.disable();
            assertEquals(0, timer.cancelCount);
            verify(plugin.manager).close();
            verify(plugin).stopAllPluginLogger();
        } finally {
            serverField.set(null, previous);
        }
    }

    /** 未スケジュールの親でも、起動済みの非同期子タスクは停止する。 */
    @Test
    public void stopsChildOfUnscheduledAsyncTimer() throws Exception {
        checkAsyncChildCleanup(false, true);
    }

    /** スケジュール済みの親は従来どおり親子両方を停止する。 */
    @Test
    public void stopsChildOfScheduledAsyncTimer() throws Exception {
        checkAsyncChildCleanup(true, true);
    }

    /** 子タスクも未スケジュールならキャンセルしない。 */
    @Test
    public void skipsUnscheduledAsyncChild() throws Exception {
        checkAsyncChildCleanup(false, false);
    }

    /** 親子の状態に応じたキャンセルと子への停止通知を確認する。 */
    private void checkAsyncChildCleanup(boolean parentScheduled, boolean childScheduled) throws Exception {
        Server server = mock(Server.class);
        BukkitScheduler scheduler = mock(BukkitScheduler.class);
        when(server.getScheduler()).thenReturn(scheduler);

        Field serverField = Bukkit.class.getDeclaredField("server");
        serverField.setAccessible(true);
        Object previous = serverField.get(null);
        serverField.set(null, server);
        try {
            TestAsyncFrame parent = new TestAsyncFrame(plugin, 10, parentScheduled);
            TestAsyncFrame child = new TestAsyncFrame(plugin, 20, childScheduled);
            parent.attachChild(child);

            ((TimerFrame) parent).cancelIfScheduled();

            assertTrue(child.stopped());
            if (childScheduled) {
                verify(scheduler).cancelTask(20);
            } else {
                verify(scheduler, never()).cancelTask(20);
            }
            if (parentScheduled) {
                verify(scheduler).cancelTask(10);
            } else {
                verify(scheduler, never()).cancelTask(10);
            }
        } finally {
            serverField.set(null, previous);
        }
    }

    private static class RecordingTimer extends TimerFrame {
        private boolean scheduled;
        private boolean failOnCancel;
        private int cancelCount;
        private int unscheduledCount;

        RecordingTimer(PluginFrame plugin) {
            super(plugin, "test");
        }

        @Override
        public synchronized int getTaskId() {
            return scheduled ? 1 : super.getTaskId();
        }

        @Override
        public synchronized void cancel() {
            if (failOnCancel) {
                throw new IllegalStateException("cancel failed");
            }
            cancelCount++;
        }

        @Override
        protected void onUnscheduledStop() {
            unscheduledCount++;
        }

        @Override
        public void run() {
        }

    }

    private static class TestAsyncFrame extends AsyncFrame {
        private final int taskId;
        private final boolean scheduled;

        TestAsyncFrame(PluginFrame plugin, int taskId, boolean scheduled) {
            super(plugin, "test", null);
            this.taskId = taskId;
            this.scheduled = scheduled;
        }

        void attachChild(TestAsyncFrame child) {
            parent = true;
            childFrame = child;
        }

        boolean stopped() {
            return childend;
        }

        @Override
        public synchronized int getTaskId() {
            return scheduled ? taskId : super.getTaskId();
        }

        @Override
        protected AsyncFrame clone() {
            throw new UnsupportedOperationException();
        }

        @Override
        protected void parentRun() {
        }

        @Override
        protected void childRun() {
        }

    }
}
