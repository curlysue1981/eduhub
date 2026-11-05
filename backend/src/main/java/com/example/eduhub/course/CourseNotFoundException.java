package com.example.eduhub.course;

import com.example.eduhub.common.error.NotFoundException;

/** 과정이 없을 때 던진다 (404). */
public class CourseNotFoundException extends NotFoundException {

  public CourseNotFoundException(Long id) {
    super("과정을 찾을 수 없습니다. id=" + id);
  }
}
