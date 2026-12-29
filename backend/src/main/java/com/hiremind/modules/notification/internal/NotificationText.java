package com.hiremind.modules.notification.internal;

final class NotificationText {
    static String label(String type) {
        return switch(type) {
            case "ApplicationSubmitted" -> "Đã nhận đơn ứng tuyển";
            case "ApplicationReplaced" -> "Đơn đã được thay CV";
            case "ApplicationWithdrawn" -> "Ứng viên đã rút đơn";
            case "ApplicationRejected" -> "Hồ sơ chưa được chọn";
            case "ReviewStarted" -> "Đã bắt đầu xem xét hồ sơ";
            case "Shortlisted" -> "Hồ sơ đã qua vòng xét duyệt";
            case "TermsProposed" -> "Có đề xuất thay đổi điều kiện tuyển dụng";
            case "DocumentRequested" -> "Có yêu cầu bổ sung tài liệu";
            case "InterviewInvited" -> "Có lời mời phỏng vấn";
            case "InterviewConfirmed" -> "Có phản hồi xác nhận lịch";
            case "InterviewChanged" -> "Đã thống nhất giờ phỏng vấn mới";
            case "InterviewChangeRequested" -> "Có đề nghị đổi giờ phỏng vấn";
            case "InterviewReconfirmationRequired" -> "Cần xác nhận lại giờ phỏng vấn";
            case "InterviewExpired" -> "Lời mời phỏng vấn đã hết hạn";
            case "InterviewCancelled" -> "Đã hủy buổi phỏng vấn";
            case "InterviewDeclined" -> "Ứng viên đã từ chối lời mời phỏng vấn";
            case "InterviewCompleted" -> "Đã hoàn thành vòng phỏng vấn";
            case "InterviewReminder" -> "Sắp đến giờ phỏng vấn";
            case "OfferSent" -> "Đã gửi đề nghị nhận việc";
            case "OfferAccepted" -> "Ứng viên đã nhận lời";
            case "OfferDeclined" -> "Ứng viên đã từ chối đề nghị";
            case "OfferRevoked" -> "Đã thu hồi đề nghị nhận việc";
            case "OfferExpired" -> "Đề nghị nhận việc đã hết hạn";
            case "CancellationRequested" -> "Có yêu cầu hủy sau nhận lời";
            case "CancellationConfirmed" -> "Đã hủy sau nhận lời";
            case "CancellationEscalated" -> "Yêu cầu hủy cần hỗ trợ xác minh";
            case "CancellationResolved" -> "Đã có kết luận về yêu cầu hủy";
            case "HireConfirmed" -> "Công ty đã xác nhận tuyển";
            default -> "Đơn ứng tuyển có cập nhật";
        };
    }
    private NotificationText() {}
}
