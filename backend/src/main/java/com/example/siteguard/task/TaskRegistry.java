package com.example.siteguard.task;

import com.example.siteguard.common.AppLogger;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;

/**
 * 任务注册表：内存态存储，进程重启即清空，符合 demo 定位。
 * <p>只保留最近 {@value #MAX_TASKS} 个任务，超出后从最旧的已完成任务开始清理。</p>
 */
public final class TaskRegistry {

    private static final AppLogger LOG = AppLogger.get(TaskRegistry.class);

    private static final int MAX_TASKS = 50;

    private final Map<String, ScanTask> tasks = new ConcurrentHashMap<>();

    private final Map<String, Future<?>> futures = new ConcurrentHashMap<>();

    private final Map<String, ScanTask> ordered = new LinkedHashMap<>();

    public synchronized void register(ScanTask task) {
        tasks.put(task.taskId(), task);
        ordered.put(task.taskId(), task);
        while (ordered.size() > MAX_TASKS) {
            String oldestFinished = oldestFinishedId();
            if (oldestFinished == null) {
                break;
            }
            ordered.remove(oldestFinished);
            tasks.remove(oldestFinished);
            futures.remove(oldestFinished);
            LOG.debug("内存任务已满，清理旧任务 {}", oldestFinished);
        }
    }

    private String oldestFinishedId() {
        for (Map.Entry<String, ScanTask> entry : ordered.entrySet()) {
            if (!entry.getValue().isRunning()) {
                return entry.getKey();
            }
        }
        return null;
    }

    public void bindFuture(String taskId, Future<?> future) {
        futures.put(taskId, future);
    }

    public ScanTask find(String taskId) {
        return taskId == null ? null : tasks.get(taskId);
    }

    public synchronized List<ScanTask> recent(int limit) {
        Collection<ScanTask> values = ordered.values();
        List<ScanTask> all = new ArrayList<>(values);
        List<ScanTask> result = new ArrayList<>(Math.min(limit, all.size()));
        for (int i = all.size() - 1; i >= 0 && result.size() < limit; i--) {
            result.add(all.get(i));
        }
        return result;
    }

    /**
     * 取消任务：先置取消标记让工作线程自己收尾，再打断执行线程。
     */
    public boolean cancel(String taskId) {
        ScanTask task = find(taskId);
        if (task == null || !task.isRunning()) {
            return false;
        }
        task.requestCancel();
        Future<?> future = futures.get(taskId);
        if (future != null) {
            future.cancel(true);
        }
        return true;
    }

    /**
     * 删除任务：运行中的先取消，再进行内存清理。
     */
    public boolean delete(String taskId) {
        ScanTask task;
        synchronized (this) {
            task = tasks.remove(taskId);
            ordered.remove(taskId);
        }
        futures.remove(taskId);
        if (task == null) {
            return false;
        }
        if (task.isRunning()) {
            task.requestCancel();
            task.finishCancelled();
        }
        return true;
    }

    public int size() {
        return tasks.size();
    }
}
