from pydantic_settings import BaseSettings


class Settings(BaseSettings):
    app_name: str = "QuantPulse Quantitative Signal API"
    app_env: str = "development"
    database_url: str = "postgresql+asyncpg://quantpulse:quantpulse_dev@localhost:5432/quantpulse"
    redis_url: str = "redis://localhost:6379/0"
    max_candle_age_seconds: int = 900
    min_risk_reward_ratio: float = 1.5
    min_calibrated_confidence: float = 0.58
    min_indicator_agreement: int = 3
    allowed_origins: str = "*"
    alpha_vantage_api_key: str = ""
    twelve_data_api_key: str = ""

    class Config:
        env_file = ".env"
        extra = "ignore"


settings = Settings()
