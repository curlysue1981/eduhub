package com.example.eduhub.course;

import com.example.eduhub.common.error.NotFoundException;

/** 회차가 없을 때 던진다 (404). */
public class SessionNotFoundException extends NotFoundException {

  public SessionNotFoundException(Long id) {
    super("회차를 찾을 수 없습니다. id=" + id);
  }
}
