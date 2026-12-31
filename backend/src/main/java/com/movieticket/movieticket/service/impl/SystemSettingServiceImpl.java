package com.movieticket.movieticket.service.impl;

import com.movieticket.movieticket.entity.SystemSetting;
import com.movieticket.movieticket.repository.SystemSettingRepository;
import com.movieticket.movieticket.service.SystemSettingService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

@Service
@RequiredArgsConstructor
public class SystemSettingServiceImpl implements SystemSettingService {

    private final SystemSettingRepository systemSettingRepository;

    @Override
    public SystemSetting getSettingByKey(String key) {
        return systemSettingRepository.findBySettingKey(key).orElse(null);
    }

    @Override
    public Integer getIntegerSetting(String key, Integer defaultValue) {
        SystemSetting setting = getSettingByKey(key);
        if (setting == null) {
            return defaultValue;
        }
        try {
            return Integer.parseInt(setting.getSettingValue());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    @Override
    public Double getDoubleSetting(String key, Double defaultValue) {
        SystemSetting setting = getSettingByKey(key);
        if (setting == null) {
            return defaultValue;
        }
        try {
            return Double.parseDouble(setting.getSettingValue());
        } catch (NumberFormatException e) {
            return defaultValue;
        }
    }

    @Override
    public String getStringSetting(String key, String defaultValue) {
        SystemSetting setting = getSettingByKey(key);
        return setting != null ? setting.getSettingValue() : defaultValue;
    }

    @Override
    public Boolean getBooleanSetting(String key, Boolean defaultValue) {
        SystemSetting setting = getSettingByKey(key);
        if (setting == null) {
            return defaultValue;
        }
        return Boolean.parseBoolean(setting.getSettingValue());
    }

    @Override
    @Transactional
    public SystemSetting updateSetting(String key, String value) {
        SystemSetting setting = systemSettingRepository.findBySettingKey(key)
                .orElseThrow(() -> new RuntimeException("Setting not found: " + key));
        setting.setSettingValue(value);
        return systemSettingRepository.save(setting);
    }

    @Override
    public List<SystemSetting> getAllSettings() {
        return systemSettingRepository.findAll();
    }

    @Override
    @Transactional
    public void initializeDefaultSettings() {
        // MIN_HOURS_BEFORE_CANCEL - Số giờ tối thiểu trước suất chiếu để hủy vé
        if (systemSettingRepository.findBySettingKey("MIN_HOURS_BEFORE_CANCEL").isEmpty()) {
            SystemSetting setting = new SystemSetting();
            setting.setSettingKey("MIN_HOURS_BEFORE_CANCEL");
            setting.setSettingValue("48");
            setting.setDescription("Số giờ tối thiểu trước suất chiếu để được phép hủy vé (mặc định 48 giờ = 2 ngày)");
            setting.setDataType("INTEGER");
            systemSettingRepository.save(setting);
        }

        // REFUND_PERCENTAGE - Tỷ lệ hoàn tiền khi hủy vé
        if (systemSettingRepository.findBySettingKey("REFUND_PERCENTAGE").isEmpty()) {
            SystemSetting setting = new SystemSetting();
            setting.setSettingKey("REFUND_PERCENTAGE");
            setting.setSettingValue("80");
            setting.setDescription("Tỷ lệ phần trăm hoàn tiền khi hủy vé (mặc định 80%)");
            setting.setDataType("DECIMAL");
            systemSettingRepository.save(setting);
        }

        // POINTS_PER_THOUSAND - Số điểm tích lũy cho mỗi 1000đ chi tiêu
        if (systemSettingRepository.findBySettingKey("POINTS_PER_THOUSAND").isEmpty()) {
            SystemSetting setting = new SystemSetting();
            setting.setSettingKey("POINTS_PER_THOUSAND");
            setting.setSettingValue("1");
            setting.setDescription("Số điểm thưởng cho mỗi 1000đ chi tiêu (mặc định 1 điểm)");
            setting.setDataType("INTEGER");
            systemSettingRepository.save(setting);
        }

        // MAX_TICKETS_PER_BOOKING - Số lượng vé tối đa cho một lần đặt
        if (systemSettingRepository.findBySettingKey("MAX_TICKETS_PER_BOOKING").isEmpty()) {
            SystemSetting setting = new SystemSetting();
            setting.setSettingKey("MAX_TICKETS_PER_BOOKING");
            setting.setSettingValue("10");
            setting.setDescription("Số lượng vé tối đa có thể đặt trong một lần (mặc định 10 vé)");
            setting.setDataType("INTEGER");
            systemSettingRepository.save(setting);
        }

        addDefault("HOLD_TTL_MINUTES", "10", "Thời gian giữ ghế (phút)", "INTEGER");
        addDefault("TICKET_DISCOUNT_ADULT", "0", "Giảm giá vé người lớn (%)", "DECIMAL");
        addDefault("TICKET_DISCOUNT_CHILD", "40", "Giảm giá vé trẻ em (%)", "DECIMAL");
        addDefault("TICKET_DISCOUNT_STUDENT", "20", "Giảm giá vé học sinh, sinh viên (%)", "DECIMAL");
        addDefault("TICKET_DISCOUNT_SENIOR", "30", "Giảm giá vé người cao tuổi (%)", "DECIMAL");
        addDefault("SEAT_MULTIPLIER_NORMAL", "1.0", "Hệ số ghế thường", "DECIMAL");
        addDefault("SEAT_MULTIPLIER_VIP", "1.3", "Hệ số ghế VIP", "DECIMAL");
        addDefault("SEAT_MULTIPLIER_COUPLE", "1.8", "Hệ số ghế đôi", "DECIMAL");
        addDefault("MAX_TOTAL_DISCOUNT_PERCENT", "50", "Giới hạn tổng giảm giá (%)", "DECIMAL");
    }

    private void addDefault(String key, String value, String description, String type) {
        if (systemSettingRepository.findBySettingKey(key).isEmpty()) {
            SystemSetting setting = new SystemSetting();
            setting.setSettingKey(key);
            setting.setSettingValue(value);
            setting.setDescription(description);
            setting.setDataType(type);
            systemSettingRepository.save(setting);
        }
    }
}
