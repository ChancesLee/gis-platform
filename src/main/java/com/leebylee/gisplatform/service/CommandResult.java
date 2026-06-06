package com.leebylee.gisplatform.service;

/**
 * 外部命令执行结果。
 *
 * @param exitCode 退出码
 * @param output 标准输出和错误输出
 */
public record CommandResult(int exitCode, String output) {
}
