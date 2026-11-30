package com.orbit.app.feature.spacetemplate

import com.orbit.app.domain.model.SpaceTemplate
import com.orbit.app.domain.model.TemplateText
import orbit.shared.generated.resources.Res
import orbit.shared.generated.resources.ic_event
import orbit.shared.generated.resources.ic_group
import orbit.shared.generated.resources.ic_home
import orbit.shared.generated.resources.ic_task
import orbit.shared.generated.resources.template_bread
import orbit.shared.generated.resources.template_book_stay
import orbit.shared.generated.resources.template_book_transport
import orbit.shared.generated.resources.template_charger
import orbit.shared.generated.resources.template_clean_bathroom
import orbit.shared.generated.resources.template_eggs
import orbit.shared.generated.resources.template_family
import orbit.shared.generated.resources.template_family_about
import orbit.shared.generated.resources.template_family_dinner
import orbit.shared.generated.resources.template_flat
import orbit.shared.generated.resources.template_flat_about
import orbit.shared.generated.resources.template_milk
import orbit.shared.generated.resources.template_packing_list
import orbit.shared.generated.resources.template_passport
import orbit.shared.generated.resources.template_pay_rent
import orbit.shared.generated.resources.template_plan_activities
import orbit.shared.generated.resources.template_review_backlog
import orbit.shared.generated.resources.template_send_report
import orbit.shared.generated.resources.template_shopping_list
import orbit.shared.generated.resources.template_sunscreen
import orbit.shared.generated.resources.template_take_out_bins
import orbit.shared.generated.resources.template_team
import orbit.shared.generated.resources.template_team_about
import orbit.shared.generated.resources.template_team_meeting
import orbit.shared.generated.resources.template_tidy_rooms
import orbit.shared.generated.resources.template_trip
import orbit.shared.generated.resources.template_trip_about
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.StringResource

/** The string a template word is shown as. */
internal fun TemplateText.resource(): StringResource = when (this) {
    TemplateText.FLAT -> Res.string.template_flat
    TemplateText.FAMILY -> Res.string.template_family
    TemplateText.TRIP -> Res.string.template_trip
    TemplateText.TEAM -> Res.string.template_team
    TemplateText.SHOPPING_LIST -> Res.string.template_shopping_list
    TemplateText.MILK -> Res.string.template_milk
    TemplateText.BREAD -> Res.string.template_bread
    TemplateText.EGGS -> Res.string.template_eggs
    TemplateText.TAKE_OUT_BINS -> Res.string.template_take_out_bins
    TemplateText.CLEAN_BATHROOM -> Res.string.template_clean_bathroom
    TemplateText.PAY_RENT -> Res.string.template_pay_rent
    TemplateText.FAMILY_DINNER -> Res.string.template_family_dinner
    TemplateText.TIDY_ROOMS -> Res.string.template_tidy_rooms
    TemplateText.BOOK_STAY -> Res.string.template_book_stay
    TemplateText.BOOK_TRANSPORT -> Res.string.template_book_transport
    TemplateText.PACKING_LIST -> Res.string.template_packing_list
    TemplateText.PASSPORT -> Res.string.template_passport
    TemplateText.CHARGER -> Res.string.template_charger
    TemplateText.SUNSCREEN -> Res.string.template_sunscreen
    TemplateText.PLAN_ACTIVITIES -> Res.string.template_plan_activities
    TemplateText.TEAM_MEETING -> Res.string.template_team_meeting
    TemplateText.SEND_REPORT -> Res.string.template_send_report
    TemplateText.REVIEW_BACKLOG -> Res.string.template_review_backlog
}

/** A line on what a template sets up. */
internal fun SpaceTemplate.about(): StringResource = when (this) {
    SpaceTemplate.FLAT -> Res.string.template_flat_about
    SpaceTemplate.FAMILY -> Res.string.template_family_about
    SpaceTemplate.TRIP -> Res.string.template_trip_about
    SpaceTemplate.TEAM -> Res.string.template_team_about
}

internal fun SpaceTemplate.icon(): DrawableResource = when (this) {
    SpaceTemplate.FLAT -> Res.drawable.ic_home
    SpaceTemplate.FAMILY -> Res.drawable.ic_group
    SpaceTemplate.TRIP -> Res.drawable.ic_event
    SpaceTemplate.TEAM -> Res.drawable.ic_task
}
