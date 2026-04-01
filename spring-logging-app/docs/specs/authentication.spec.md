# Goal
Provide Authentication based on jwt token
# Interface
generate one interface which will validate each request before processing and throw Authentication Failure error if valid jwt token not passed
AuthenticationFilter class
# Business Rules
BR-01: validate jwt token
BR-02: Validate validity of jwt token
BR-03: Each https request first needs to validate before processing with request and Throw the Authentication Failure if invalid Jwt passed or no Jwt Passed
BR-04: Validate valid signature in jwt token
BR-05: allow only username with email contains jeavio as domain name
# Error Conditions
AUTHENTICATION_FAILURE: no JWT provided or invalida JWT token