package com.leebylee.gisplatform.model;

/**
 * 导入任务视图对象。
 *
 * @param taskId 任务ID
 * @param status 任务状态
 * @param message 任务消息
 */
public record ImportTaskVo(String taskId, String status, String message) {
}
