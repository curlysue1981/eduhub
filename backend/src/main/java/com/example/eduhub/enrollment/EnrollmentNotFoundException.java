package com.example.eduhub.enrollment;

import com.example.eduhub.common.error.NotFoundException;

/** 신청이 없거나 본인 것이 아닐 때 던진다 (404, D-36). 둘을 구분하지 않아 존재 여부가 드러나지 않는다. */
public class EnrollmentNotFoundException extends NotFoundException {

  public EnrollmentNotFoundException(Long id) {
    super("신청을 찾을 수 없습니다. id=" + id);
  }
}
