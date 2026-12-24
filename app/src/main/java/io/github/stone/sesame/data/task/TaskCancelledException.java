package io.github.stone.sesame.data.task;

/**
 * 切号/停止任务时用于打断旧任务线程的取消异常。
 * 只在任务线程内部流转，不应当作为错误日志输出。
 */
public class TaskCancelledException extends RuntimeException {

    public TaskCancelledException() {
        super("task cancelled");
    }
}
