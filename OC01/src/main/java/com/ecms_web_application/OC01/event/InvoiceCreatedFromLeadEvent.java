package com.ecms_web_application.OC01.event;

/** Phát sau khi TVV/Admin tạo hóa đơn từ lead (đã lưu thành công). */
public record InvoiceCreatedFromLeadEvent(Long invoiceId) { }
