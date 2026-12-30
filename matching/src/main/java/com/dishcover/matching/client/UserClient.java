package com.dishcover.matching.client;

import com.dishcover.matching.exception.ApiExceptions.UpstreamUnavailableException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.Arrays;
import java.util.List;

/**
 * Gọi User Service để lấy hồ sơ ăn uống và mục tiêu calo — specs/matching-service.md mục 3.1.
 */
@Component
public class UserClient {

    private final RestClient restClient;

    /**
     * @param builder builder RestClient dùng chung của service (timeout áp qua {@code RestClientCustomizer})
     * @param baseUrl địa chỉ gốc của User Service, nạp từ {@code services.user-url}
     */
    public UserClient(RestClient.Builder builder,
                       @Value("${services.user-url}") String baseUrl) {
        this.restClient = builder.baseUrl(baseUrl).build();
    }

    /**
     * Lấy toàn bộ hồ sơ ăn uống trong 1 lần gọi — {@code MatchingService.suggest()} tự tách dị
     * ứng, chế độ ăn và tag ưa thích, tránh gọi nhiều lần tới cùng 1 endpoint (xem docs/specs/diet-direction-recommendation.md mục 8.4).
     * Fail-closed: KHÔNG được coi User Service lỗi là "không dị ứng gì", vì có thể gợi ý món chứa
     * dị ứng thật của người dùng — nguy hiểm hơn hẳn việc tạm ngừng gợi ý.
     *
     * @param bearerToken header Authorization ("Bearer &lt;token&gt;") của người dùng đang gọi
     * @return toàn bộ hồ sơ ăn uống của người dùng
     * @throws com.dishcover.matching.exception.ApiExceptions.UpstreamUnavailableException nếu User
     *         Service không khả dụng
     */
    @CircuitBreaker(name = "user-service", fallbackMethod = "fallbackGetDietaryPreferences")
    public List<DietaryPreferenceDto> getDietaryPreferences(String bearerToken) {
        DietaryPreferenceDto[] prefs = restClient.get()
                .uri("/users/me/dietary-preferences")
                .header(HttpHeaders.AUTHORIZATION, bearerToken)
                .retrieve()
                .body(DietaryPreferenceDto[].class);
        return prefs == null ? List.of() : Arrays.asList(prefs);
    }

    @SuppressWarnings("unused")
    private List<DietaryPreferenceDto> fallbackGetDietaryPreferences(String bearerToken, Throwable ex) {
        throw new UpstreamUnavailableException(
                "Không xác nhận được hồ sơ ăn uống, tạm ngừng gợi ý để đảm bảo an toàn");
    }

    /**
     * Lấy mục tiêu calo/bữa (mục tiêu/ngày chia 3) của người dùng, cho {@link
     * com.dishcover.matching.scoring.CalorieProximityRule}. Khác {@link #getDietaryPreferences}: đây
     * KHÔNG phải rủi ro an toàn — User Service lỗi/timeout chỉ khiến rule tự thành no-op (fail-open,
     * trả null) thay vì chặn toàn bộ gợi ý.
     *
     * @param bearerToken header Authorization ("Bearer &lt;token&gt;") của người dùng đang gọi
     * @return calo mục tiêu/bữa, hoặc null nếu chưa đặt mục tiêu hoặc User Service không khả dụng
     */
    @CircuitBreaker(name = "user-service", fallbackMethod = "fallbackGetCalorieTargetPerMeal")
    public Integer getCalorieTargetPerMeal(String bearerToken) {
        CalorieGoalDto goal = restClient.get()
                .uri("/users/me/calorie-goal")
                .header(HttpHeaders.AUTHORIZATION, bearerToken)
                .retrieve()
                .body(CalorieGoalDto.class);
        if (goal == null || goal.calorieTarget() == null) {
            return null;
        }
        return goal.calorieTarget() / 3;
    }

    @SuppressWarnings("unused")
    private Integer fallbackGetCalorieTargetPerMeal(String bearerToken, Throwable ex) {
        return null;
    }
}
